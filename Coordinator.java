package br.edu.avaliacao;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/** Coordenador TCP: distribui blocos dinamicamente, reenvia blocos interrompidos e agrega resultados. */
public final class Coordinator {
    private Coordinator() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 7) {
            System.out.println("Uso: Coordinator <squares|primes> <concurrent|parallel> <N> <workers> <blockSize> <port> <parallelism>");
            System.exit(1);
        }
        String operation = args[0].toLowerCase();
        String mode = args[1].toLowerCase();
        long n = Long.parseLong(args[2]);
        int workers = Integer.parseInt(args[3]);
        long blockSize = Long.parseLong(args[4]);
        int port = Integer.parseInt(args[5]);
        int parallelism = Integer.parseInt(args[6]);

        if (!(operation.equals("squares") || operation.equals("primes")))
            throw new IllegalArgumentException("A operação deve ser squares ou primes.");
        if (!(mode.equals("concurrent") || mode.equals("parallel")))
            throw new IllegalArgumentException("O modo deve ser concurrent ou parallel.");
        if (n < 1 || workers < 1 || blockSize < 1 || port < 0 || port > 65535 || parallelism < 1)
            throw new IllegalArgumentException("Parâmetros numéricos inválidos.");

        TaskManager tasks = new TaskManager(n, blockSize, workers);
        AtomicReference<BigInteger> total = new AtomicReference<>(BigInteger.ZERO);
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch finished = new CountDownLatch(workers);
        long started;

        try (ServerSocket server = port == 0
                ? new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
                : new ServerSocket(port)) {
            System.out.printf("Coordenador aguardando %d trabalhador(es) em %d...%n", workers,
                    server.getLocalPort());
            Socket[] clients = new Socket[workers];
            for (int i = 0; i < workers; i++) {
                clients[i] = server.accept();
                clients[i].setTcpNoDelay(true);
                System.out.printf("Trabalhador conectado: %s%n", clients[i].getRemoteSocketAddress());
            }
            started = System.nanoTime();
            for (Socket client : clients) {
                pool.submit(() -> handleWorker(client, operation, mode, n, parallelism,
                        tasks, total, finished));
            }
            finished.await();
            if (!tasks.isComplete()) {
                throw new IllegalStateException("Execução interrompida: nem todos os blocos foram concluídos. " +
                        "Mantenha pelo menos um Worker ativo para receber blocos reenviados.");
            }
        } finally {
            pool.shutdownNow();
        }
        double seconds = (System.nanoTime() - started) / 1_000_000_000.0;
        String label = operation.equals("squares") ? "Soma dos quadrados" : "Quantidade de primos";
        System.out.println("\n========== RESULTADO ==========");
        System.out.println("Operação: " + label);
        System.out.println("Modo: " + mode);
        System.out.println("N: " + n);
        System.out.println("Trabalhadores configurados: " + workers);
        System.out.println("Blocos concluídos: " + tasks.getCompletedBlocks());
        System.out.println("Blocos reenviados: " + tasks.getRetriedBlocks());
        System.out.println("Resultado exato: " + total.get());
        System.out.printf("Tempo total: %.6f s%n", seconds);
        System.out.println("===============================");
    }

    private static void handleWorker(Socket socket, String operation, String mode, long n,
                                     int parallelism, TaskManager tasks,
                                     AtomicReference<BigInteger> total, CountDownLatch finished) {
        Task currentTask = null;
        try (Socket client = socket;
             DataInputStream in = new DataInputStream(client.getInputStream());
             DataOutputStream out = new DataOutputStream(client.getOutputStream())) {
            out.writeUTF("CONFIG|" + operation + "|" + mode + "|" + parallelism + "|" + n);
            out.flush();
            while (true) {
                String request = in.readUTF();
                if (!request.equals("READY")) throw new IOException("Mensagem inesperada: " + request);
                currentTask = tasks.acquire();
                if (currentTask == null) {
                    out.writeUTF("DONE");
                    out.flush();
                    break;
                }

                out.writeUTF("TASK|" + currentTask.id + "|" + currentTask.start + "|" + currentTask.end);
                out.flush();

                String[] response = in.readUTF().split("\\|", -1);
                if (response.length != 4 || !response[0].equals("RESULT"))
                    throw new IOException("Resposta inválida do trabalhador.");
                long returnedId = Long.parseLong(response[1]);
                if (returnedId != currentTask.id)
                    throw new IOException("Identificador de tarefa divergente.");
                BigInteger partial = new BigInteger(response[2]);
                total.updateAndGet(value -> value.add(partial));
                tasks.complete(currentTask);
                currentTask = null;
            }
        } catch (Exception e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            System.err.println("Trabalhador desconectado ou com falha: " + detail);
        } finally {
            if (currentTask != null) {
                tasks.retry(currentTask);
                System.err.printf("Bloco %d (%d a %d) devolvido à fila para reprocessamento.%n",
                        currentTask.id, currentTask.start, currentTask.end);
            }
            tasks.workerDisconnected();
            finished.countDown();
        }
    }

    private static final class Task {
        final long id;
        final long start;
        final long end;
        Task(long id, long start, long end) {
            this.id = id;
            this.start = start;
            this.end = end;
        }
    }

    /** Controla blocos novos, blocos devolvidos e trabalhadores ainda conectados. */
    private static final class TaskManager {
        private final long n;
        private final long blockSize;
        private final ArrayDeque<Task> retryQueue = new ArrayDeque<>();
        private long nextStart = 1;
        private long nextId = 1;
        private int inProgress = 0;
        private int activeWorkers;
        private int completedBlocks = 0;
        private int retriedBlocks = 0;

        TaskManager(long n, long blockSize, int workers) {
            this.n = n;
            this.blockSize = blockSize;
            this.activeWorkers = workers;
        }

        synchronized Task acquire() throws IOException {
            while (retryQueue.isEmpty() && nextStart > n && inProgress > 0 && activeWorkers > 0) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Espera por bloco interrompida.", e);
                }
            }
            if (!retryQueue.isEmpty()) {
                inProgress++;
                return retryQueue.removeFirst();
            }
            if (nextStart <= n) {
                long start = nextStart;
                long remaining = n - start;
                long end = remaining < blockSize - 1 ? n : start + blockSize - 1;
                nextStart = end == Long.MAX_VALUE ? Long.MAX_VALUE : end + 1;
                inProgress++;
                return new Task(nextId++, start, end);
            }
            if (inProgress == 0) return null;
            if (activeWorkers == 0) throw new IOException("Todos os trabalhadores foram desconectados antes da conclusão.");
            return null;
        }

        synchronized void complete(Task task) {
            inProgress--;
            completedBlocks++;
            notifyAll();
        }

        synchronized void retry(Task task) {
            inProgress--;
            retryQueue.addFirst(task);
            retriedBlocks++;
            notifyAll();
        }

        synchronized void workerDisconnected() {
            activeWorkers--;
            notifyAll();
        }

        synchronized int getCompletedBlocks() { return completedBlocks; }
        synchronized int getRetriedBlocks() { return retriedBlocks; }
        synchronized boolean isComplete() {
            return nextStart > n && retryQueue.isEmpty() && inProgress == 0;
        }
    }
}
