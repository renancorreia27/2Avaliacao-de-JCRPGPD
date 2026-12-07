package br.edu.avaliacao;

import java.io.*;
import java.net.*;
import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;

/** Menu e lado cliente do protocolo HYBRID4. */
public final class HybridClient {
    record Result(String value, double seconds, long cloudBlocks, long clientBlocks,
                  long cloudNumbers, long clientNumbers,
                  double criticalComputeSeconds, double residualSeconds) {
        void print() {
            System.out.printf(Locale.forLanguageTag("pt-BR"),
                "Resultado exato: %s%nTempo total: %.6f s%n" +
                "Maior tempo acumulado de calculo por Worker: %.6f s%n" +
                "Tempo residual estimado: %.6f s%n" +
                "VPS: %d blocos / %d numeros%nPC: %d blocos / %d numeros%n",
                value, seconds, criticalComputeSeconds, residualSeconds,
                cloudBlocks, cloudNumbers, clientBlocks, clientNumbers);
            System.out.println("Observacao: residual inclui rede, espera e gerenciamento; NAO e latencia pura.");
        }
    }
    private record TimedResult(BigInteger value, long elapsedNanos) {}

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "132.226.87.110";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5050;
        Scanner s = new Scanner(System.in);
        while (true) {
            System.out.println("\n=== AGENTE VPS + PC ===");
            System.out.println("1 - Quadrados concorrente (1 milhao)");
            System.out.println("2 - Quadrados paralelo (1 milhao)");
            System.out.println("3 - Quadrados paralelo com afinidade (10 milhoes)");
            System.out.println("4 - Benchmark e relatorios HTML/CSV");
            System.out.println("5 - Calculo personalizado");
            System.out.println("0 - Sair");
            if (!s.hasNextLine()) return;
            String option = s.nextLine().trim();
            try {
                switch (option) {
                    case "0" -> { return; }
                    case "1" -> run(host,port,new HybridServer.Job("squares","concurrent",1_000_000,50_000,1,1,1,false)).print();
                    case "2" -> run(host,port,new HybridServer.Job("squares","parallel",1_000_000,50_000,4,1,1,false)).print();
                    case "3" -> run(host,port,new HybridServer.Job("squares","parallel",10_000_000,500_000,4,1,1,true)).print();
                    case "4" -> benchmarkMenu(s,host,port);
                    case "5" -> {
                        String operation = ask(s,"Operacao (squares/primes): ");
                        long n = readLong(s,"N: "), block = readLong(s,"Bloco: ");
                        int threads = readInt(s,"Threads por Worker (1-4): ");
                        int cloud = readInt(s,"Workers VPS: "),client = readInt(s,"Workers PC: ");
                        String mode = ask(s,"Modo (concurrent/parallel): ");
                        boolean affinity = ask(s,"Afinidade (s/n): ").equalsIgnoreCase("s");
                        run(host,port,new HybridServer.Job(operation,mode,n,block,threads,cloud,client,affinity)).print();
                    }
                    default -> System.out.println("Opcao invalida.");
                }
            } catch (Exception e) {
                System.err.println("Falha: " + e.getMessage());
            }
        }
    }

    private static void benchmarkMenu(Scanner s, String host, int port) throws Exception {
        while (true) {
            System.out.println("\n=== BENCHMARK DISTRIBUIDO ===");
            System.out.println("1 - Leve: quadrados 1 milhao | primos 100 mil");
            System.out.println("2 - Medio: quadrados 10 milhoes | primos 300 mil");
            System.out.println("3 - Pesado: quadrados 100 milhoes | primos 1 milhao");
            System.out.println("4 - Personalizado: N, bloco, threads e repeticoes");
            System.out.println("5 - Comparar todos (relatorio consolidado)");
            System.out.println("0 - Voltar");
            if (!s.hasNextLine()) return;
            String opt=s.nextLine().trim();
            if (opt.equals("0")) return;
            switch(opt) {
                case "1","2","3" -> {
                    HybridBenchmark.Profile p = HybridBenchmark.preset(Integer.parseInt(opt));
                    HybridBenchmark.runProfile(host,port,p,"both");
                }
                case "4" -> {
                    String operation=ask(s,"Operacao (1 quadrados, 2 primos, 3 ambas): ");
                    operation=switch(operation) {case "1"->"squares"; case "2"->"primes";case "3"->"both";default->throw new IllegalArgumentException("Operacao invalida");};
                    long n=readLong(s,"N: "),block=readLong(s,"Tamanho do bloco: ");
                    int threads=readInt(s,"Threads por Worker (1-4): ");
                    int reps=readInt(s,"Repeticoes por cenario (1-10): ");
                    HybridBenchmark.runProfile(host,port,new HybridBenchmark.Profile("personalizado",n,block,n,block,threads,reps),operation);
                }
                case "5" -> HybridBenchmark.runAll(host,port);
                default -> System.out.println("Opcao invalida.");
            }
        }
    }
    static String ask(Scanner s,String prompt) { System.out.print(prompt);return s.nextLine().trim(); }
    static int readInt(Scanner s,String prompt) { return Integer.parseInt(ask(s,prompt)); }
    static long readLong(Scanner s,String prompt) { return Long.parseLong(ask(s,prompt)); }

    static Result run(String host,int port,HybridServer.Job j) throws Exception {
        j.validate();
        List<HybridCompute> workers=new ArrayList<>();
        ExecutorService pool=null;
        try(Socket socket=new Socket()) {
            for(int k=0;k<j.client();k++) workers.add(new HybridCompute(j.mode(),j.threads(),j.affinity()));
            if(j.client()>0) pool=Executors.newFixedThreadPool(j.client());
            socket.connect(new InetSocketAddress(host,port),10000);
            socket.setSoTimeout(HybridServer.TIMEOUT);
            socket.setTcpNoDelay(true);
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            out.writeUTF("HYBRID4");
            j.write(out);out.flush();
            String response=in.readUTF();
            if(!response.equals("OK")) throw new IOException(response);
            out.writeUTF("READY");out.flush();
            while(true) {
                String command=in.readUTF();
                if(command.equals("DONE")) return new Result(in.readUTF(),in.readDouble(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readDouble(),in.readDouble());
                if(command.startsWith("ERROR|")) throw new IOException(command);
                if(!command.equals("TASKS")) throw new IOException("Protocolo inesperado: " + command);
                int count=in.readInt();
                if(count<1 || count>workers.size()) throw new IOException("Lote invalido");
                List<Future<TimedResult>> futures=new ArrayList<>();
                for(int k=0;k<count;k++) {
                    long a=in.readLong(),b=in.readLong();
                    if(a<1||b<a||b>j.n()||b-a+1>j.block()) throw new IOException("Bloco invalido");
                    HybridCompute w=workers.get(k);
                    futures.add(pool.submit(()->{
                        long start=System.nanoTime();
                        BigInteger value=w.calculate(j.operation(),a,b);
                        return new TimedResult(value,System.nanoTime()-start);
                    }));
                }
                out.writeUTF("RESULTS");
                for(Future<TimedResult> f:futures) {
                    TimedResult result=f.get();
                    out.writeUTF(result.value().toString());
                    out.writeLong(result.elapsedNanos());
                }
                out.flush();
            }
        } finally {
            if(pool!=null) pool.shutdownNow();
            for(HybridCompute w:workers) w.close();
        }
    }
}
