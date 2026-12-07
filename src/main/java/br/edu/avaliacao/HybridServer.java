package br.edu.avaliacao;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.*;

/** Serviço TCP permanente: um trabalho por vez, com um Worker cloud e um remoto. */
public final class HybridServer {
    static final int TIMEOUT = 120_000;
    static final int MAX_THREADS = 4;
    record Job(String operation, String mode, long n, long block, int threads) {
        void validate() {
            if (!operation.equals("squares") && !operation.equals("primes")) throw new IllegalArgumentException("Operacao invalida");
            if (!mode.equals("concurrent") && !mode.equals("parallel")) throw new IllegalArgumentException("Modo invalido");
            long limit = operation.equals("squares") ? 100_000_000L : 10_000_000L;
            if (n < 2 || n > limit || block < 1 || block >= n || block < (n+9999)/10000 || threads < 1 || threads > MAX_THREADS)
                throw new IllegalArgumentException("Limites: N 2.."+limit+", bloco menor que N, ate 10000 blocos, threads 1..4");
        }
    }
    record Block(long start, long end) {}
    static final class Queue {
        private long next = 1;
        private final Job job;
        Queue(Job job) { this.job = job; }
        synchronized Block take() {
            if (next > job.n) return null;
            long start = next, end = Math.min(job.n, start + job.block - 1);
            next = end + 1;
            return new Block(start, end);
        }
    }
    record Partial(BigInteger sum, long blocks, long numbers) {}
    public static void main(String[] args) throws Exception {
        String token = System.getenv("HYBRID_TOKEN");
        if (token == null || token.length() < 16) throw new IllegalArgumentException("Defina HYBRID_TOKEN com pelo menos 16 caracteres");
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5050;
        String bind = args.length > 1 ? args[1] : "127.0.0.1";
        try (ServerSocket server = new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(bind, port));
            System.out.printf("Servidor hibrido ouvindo em %s:%d%n", bind, port);
            while (true) {
                try (Socket socket = server.accept()) {
                    socket.setSoTimeout(TIMEOUT);
                    socket.setTcpNoDelay(true);
                    handle(socket, token);
                } catch (Exception e) { System.err.println("Sessao encerrada: " + e); }
            }
        }
    }
    private static void handle(Socket socket, String token) throws IOException {
        DataInputStream in = new DataInputStream(socket.getInputStream());
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        try {
            if (!in.readUTF().equals("HYBRID1") || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), in.readUTF().getBytes(StandardCharsets.UTF_8))) {
                out.writeUTF("ERROR|Autenticacao invalida"); out.flush(); return;
            }
            Job job = new Job(in.readUTF(), in.readUTF(), in.readLong(), in.readLong(), in.readInt());
            job.validate();
            int cloudThreads = Math.min(job.threads, Runtime.getRuntime().availableProcessors());
            Queue queue = new Queue(job);
            // Reserva um bloco para cada maquina antes de iniciar a distribuicao dinamica.
            Block firstCloud = queue.take(), firstClient = queue.take();
            out.writeUTF("OK"); out.flush();
            ExecutorService executor = Executors.newSingleThreadExecutor();
            long start = System.nanoTime();
            Future<Partial> cloud = executor.submit(() -> local(job, queue, firstCloud, cloudThreads));
            try {
                BigInteger remoteSum = BigInteger.ZERO;
                long remoteBlocks = 0, remoteNumbers = 0;
                for (Block b = firstClient; b != null; b = queue.take()) {
                    out.writeUTF("TASK"); out.writeLong(b.start); out.writeLong(b.end); out.flush();
                    if (!in.readUTF().equals("RESULT")) throw new IOException("Resposta invalida");
                    BigInteger value = new BigInteger(in.readUTF());
                    if (value.signum() < 0) throw new IOException("Resultado negativo");
                    remoteSum = remoteSum.add(value);
                    remoteBlocks++; remoteNumbers += b.end - b.start + 1;
                }
                Partial p = cloud.get();
                if (p.numbers + remoteNumbers != job.n) throw new IllegalStateException("Intervalo incompleto");
                double seconds = (System.nanoTime()-start)/1e9;
                BigInteger total = p.sum.add(remoteSum);
                out.writeUTF("DONE"); out.writeUTF(total.toString()); out.writeDouble(seconds);
                out.writeLong(p.blocks); out.writeLong(remoteBlocks); out.writeLong(p.numbers); out.writeLong(remoteNumbers); out.flush();
                System.out.printf("%s %s N=%d resultado=%s cloud=%d cliente=%d tempo=%.6fs%n", job.operation, job.mode, job.n, total, p.numbers, remoteNumbers, seconds);
            } finally {
                cloud.cancel(true); executor.shutdownNow();
                // Nao aceite outro trabalho enquanto o calculo anterior ainda estiver terminando.
                try { executor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
        } catch (Exception e) {
            out.writeUTF("ERROR|" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())); out.flush();
        }
    }
    private static Partial local(Job job, Queue queue, Block first, int threads) {
        ForkJoinPool pool = job.mode.equals("parallel") ? new ForkJoinPool(threads) : null;
        BigInteger sum = BigInteger.ZERO;
        long blocks = 0, numbers = 0;
        try {
            for (Block b = first; b != null && !Thread.currentThread().isInterrupted(); b = queue.take()) {
                sum = sum.add(RangeCalculator.calculate(job.operation, b.start, b.end, job.mode, pool));
                blocks++; numbers += b.end-b.start+1;
            }
            return new Partial(sum, blocks, numbers);
        } finally { if (pool != null) pool.shutdown(); }
    }
}
