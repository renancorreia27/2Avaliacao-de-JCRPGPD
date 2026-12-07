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
    private static final String DEFAULT_HOST = "132.226.87.110";
    private static final int DEFAULT_PORT = 5050;
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        String host = args.length > 0 ? args[0] : DEFAULT_HOST;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        while (true) {
            System.out.println("\n=== PROCESSAMENTO HIBRIDO: VPS + PC ===");
            System.out.println("Servidor: " + host + ":" + port);
            System.out.println("1 - Quadrados: teste rapido (N=1.000.000, concorrente)");
            System.out.println("2 - Quadrados: teste rapido (N=1.000.000, paralelo)");
            System.out.println("3 - Quadrados: teste maior (N=10.000.000, paralelo)");
            System.out.println("4 - Quadrados: comparar modos (N=10.000.000)");
            System.out.println("5 - Primos: teste rapido (N=100.000, paralelo)");
            System.out.println("6 - Calculo personalizado");
            System.out.println("0 - Sair");
            String option = ask(sc,"Opcao: ");
            if (option.equals("0") || option.isEmpty()) return;
            try {
                switch (option) {
                    case "1" -> run(host,port,new HybridServer.Job("squares","concurrent",1_000_000,50_000,4)).print();
                    case "2" -> run(host,port,new HybridServer.Job("squares","parallel",1_000_000,50_000,4)).print();
                    case "3" -> run(host,port,new HybridServer.Job("squares","parallel",10_000_000,500_000,4)).print();
                    case "4" -> compare(host,port);
                    case "5" -> run(host,port,new HybridServer.Job("primes","parallel",100_000,5_000,4)).print();
                    case "6" -> {
                        String op = ask(sc,"Operacao (1 quadrados, 2 primos): ");
                        if (!op.matches("[12]")) throw new IllegalArgumentException("Operacao invalida");
                        long n = Long.parseLong(ask(sc,"N: "));
                        long block = Long.parseLong(ask(sc,"Tamanho do bloco: "));
                        int threads = Integer.parseInt(ask(sc,"Threads por maquina (1-4): "));
                        String mode = ask(sc,"Modo (1 concorrente, 2 paralelo): ");
                        if (!mode.matches("[12]")) throw new IllegalArgumentException("Modo invalido");
                        run(host,port,new HybridServer.Job(op.equals("1")?"squares":"primes",mode.equals("1")?"concurrent":"parallel",n,block,threads)).print();
                    }
                    default -> System.out.println("Opcao invalida.");
                }
            } catch (Exception e) { System.err.println("Falha: " + e.getMessage()); }
        }
    }
    private static void compare(String host,int port) throws IOException {
        System.out.println("\nConcorrente:");
        Result a = run(host,port,new HybridServer.Job("squares","concurrent",10_000_000,500_000,4)); a.print();
        System.out.println("\nParalelo:");
        Result b = run(host,port,new HybridServer.Job("squares","parallel",10_000_000,500_000,4)); b.print();
        System.out.println("Resultados iguais: " + a.value.equals(b.value));
        if (b.seconds > 0) System.out.printf("Speedup (concorrente/paralelo): %.3fx%n", a.seconds/b.seconds);
    }
    private static String ask(Scanner sc,String prompt) { System.out.print(prompt); return sc.hasNextLine()?sc.nextLine().trim():""; }
    static Result run(String host,int port,HybridServer.Job job) throws IOException {
        job.validate();
        ForkJoinPool pool = job.mode().equals("parallel") ? new ForkJoinPool(job.threads()) : null;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host,port),10_000); socket.setSoTimeout(HybridServer.TIMEOUT); socket.setTcpNoDelay(true);
            DataInputStream in = new DataInputStream(socket.getInputStream()); DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeUTF("HYBRID2"); out.writeUTF(job.operation()); out.writeUTF(job.mode()); out.writeLong(job.n()); out.writeLong(job.block()); out.writeInt(job.threads()); out.flush();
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
