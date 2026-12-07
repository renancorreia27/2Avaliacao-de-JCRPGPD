package br.edu.avaliacao;

import java.io.*;
import java.net.*;
import java.math.BigInteger;
import java.util.Scanner;
import java.util.concurrent.ForkJoinPool;

/** Menu do cliente e Worker remoto, na mesma conexao TCP. */
public final class HybridClient {
    record Result(String value, double seconds, long cloudBlocks, long clientBlocks, long cloudNumbers, long clientNumbers) {
        void print() {
            System.out.printf("%nResultado exato: %s%nTempo: %.6f s%nVPS: %d blocos / %d numeros%nPC: %d blocos / %d numeros%n", value, seconds, cloudBlocks, cloudNumbers, clientBlocks, clientNumbers);
        }
    }
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        String host = args.length > 0 ? args[0] : ask(sc,"IP do servidor (ou 127.0.0.1 para tunel SSH): ");
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5050;
        String token = System.getenv("HYBRID_TOKEN");
        if (token == null) {
            Console console = System.console();
            if (console == null) { System.err.println("Defina HYBRID_TOKEN no ambiente."); return; }
            token = new String(console.readPassword("Token do servidor: "));
        }
        while (true) {
            System.out.println("\n=== PROCESSAMENTO HIBRIDO ===\n1 - Soma dos quadrados\n2 - Contagem de primos\n3 - Comparar concorrente e paralelo (quadrados)\n0 - Sair");
            String option = ask(sc,"Opcao: ");
            if (option.equals("0") || option.isEmpty()) return;
            if (!option.matches("[123]")) continue;
            try {
                String op = option.equals("2") ? "primes" : "squares";
                long n = Long.parseLong(ask(sc,"N: "));
                long block = Long.parseLong(ask(sc,"Tamanho do bloco (menor que N): "));
                int threads = Integer.parseInt(ask(sc,"Threads por maquina (1-4): "));
                if (option.equals("3")) {
                    Result a = run(host,port,token,new HybridServer.Job(op,"concurrent",n,block,threads));
                    Result b = run(host,port,token,new HybridServer.Job(op,"parallel",n,block,threads));
                    System.out.println("Concorrente:"); a.print(); System.out.println("Paralelo:"); b.print();
                    System.out.println("Resultados iguais: " + a.value.equals(b.value));
                } else {
                    String mode = ask(sc,"Modo (1 concorrente, 2 paralelo): ");
                    if (!mode.matches("[12]")) throw new IllegalArgumentException("Modo invalido");
                    run(host,port,token,new HybridServer.Job(op,mode.equals("1")?"concurrent":"parallel",n,block,threads)).print();
                }
            } catch (Exception e) { System.err.println("Falha: " + e.getMessage()); }
        }
    }
    private static String ask(Scanner sc,String prompt) { System.out.print(prompt); return sc.hasNextLine()?sc.nextLine().trim():""; }
    static Result run(String host,int port,String token,HybridServer.Job job) throws IOException {
        job.validate();
        ForkJoinPool pool = job.mode().equals("parallel") ? new ForkJoinPool(job.threads()) : null;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host,port),10_000); socket.setSoTimeout(HybridServer.TIMEOUT); socket.setTcpNoDelay(true);
            DataInputStream in = new DataInputStream(socket.getInputStream()); DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeUTF("HYBRID1"); out.writeUTF(token); out.writeUTF(job.operation()); out.writeUTF(job.mode()); out.writeLong(job.n()); out.writeLong(job.block()); out.writeInt(job.threads()); out.flush();
            String response = in.readUTF();
            if (!response.equals("OK")) throw new IOException(response);
            System.out.println("Calculando em conjunto com a VPS...");
            while (true) {
                String command = in.readUTF();
                if (command.equals("DONE")) return new Result(in.readUTF(),in.readDouble(),in.readLong(),in.readLong(),in.readLong(),in.readLong());
                if (!command.equals("TASK")) throw new IOException(command);
                long start = in.readLong(), end = in.readLong();
                if (start < 1 || end < start || end > job.n() || end-start+1 > job.block()) throw new IOException("Bloco invalido");
                BigInteger result = RangeCalculator.calculate(job.operation(),start,end,job.mode(),pool);
                out.writeUTF("RESULT"); out.writeUTF(result.toString()); out.flush();
            }
        } finally { if (pool != null) pool.shutdown(); }
    }
}
