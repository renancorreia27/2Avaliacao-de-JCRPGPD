package br.edu.avaliacao;

import java.io.*;
import java.math.BigInteger;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Executa os cenarios na VPS + PC e gera CSV e HTML separados e consolidados. */
final class HybridBenchmark {
    record Profile(String name, long squaresN, long squaresBlock,
                   long primesN, long primesBlock, int threads, int reps) {
        void validate(String operation) {
            if(threads<1||threads>4||reps<1||reps>10)throw new IllegalArgumentException("Threads 1..4; repeticoes 1..10");
            if((operation.equals("squares")||operation.equals("both")) && (squaresN<2||squaresN>10_000_000_000_000L||squaresBlock<1||squaresBlock>squaresN))
                throw new IllegalArgumentException("N/bloco dos quadrados invalidos");
            if((operation.equals("primes")||operation.equals("both")) && (primesN<2||primesN>10_000_000_000_000L||primesBlock<1||primesBlock>primesN))
                throw new IllegalArgumentException("N/bloco dos primos invalidos");
        }
    }
    record Row(String profile,String op,String mode,boolean affinity,int workers,int threads,int rep,
               long n,long block,HybridClient.Result result,String error){}
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    static Profile preset(int option) {
        return switch(option) {
            case 1 -> new Profile("leve", 1_000_000,50_000,100_000,5_000,4,3);
            case 2 -> new Profile("medio",10_000_000,500_000,300_000,15_000,4,3);
            case 3 -> new Profile("pesado",100_000_000,1_000_000,1_000_000,50_000,4,3);
            default -> throw new IllegalArgumentException("Perfil invalido");
        };
    }
    private static Path outputDir(String suffix) throws IOException {
        Path dir=Path.of("benchmark-results",LocalDateTime.now().format(FORMAT)+"-"+suffix);
        Files.createDirectories(dir);
        return dir;
    }
    // Compatibilidade com chamadas anteriores.
    static void run(String host,int port,long n,long block,int threads,int reps)throws Exception {
        runProfile(host,port,new Profile("personalizado",n,block,n,block,threads,reps),"both");
    }
    static void runProfile(String host,int port,Profile profile,String operation)throws Exception {
        profile.validate(operation);
        Path dir=outputDir(profile.name());
        List<Row> rows=execute(host,port,profile,operation,dir);
        System.out.println("Benchmark concluido: " + rows.stream().filter(r->r.result!=null).count()+"/"+rows.size()+" execucoes corretas");
        System.out.println("HTML: "+dir.resolve("resultados.html").toAbsolutePath());
        open(dir.resolve("resultados.html"));
    }
    static void runAll(String host,int port)throws Exception {
        Path root=outputDir("comparativo");
        List<Row> all=new ArrayList<>();
        for(int i=1;i<=3;i++) {
            Profile p=preset(i);
            Path dir=root.resolve(p.name());
            System.out.println("\n=== PERFIL "+p.name().toUpperCase(Locale.ROOT)+" ===");
            all.addAll(execute(host,port,p,"both",dir));
            writeAll(root,all);
        }
        System.out.println("\nRelatorio comparativo: "+root.resolve("comparativo.html").toAbsolutePath());
        open(root.resolve("comparativo.html"));
    }
    private static List<Row> execute(String host,int port,Profile p,String operation,Path dir)throws Exception {
        Files.createDirectories(dir);
        List<Row> rows=new ArrayList<>();
        List<String> ops=operation.equals("both")?List.of("squares","primes"):List.of(operation);
        for(String op:ops) {
            long n=op.equals("squares")?p.squaresN():p.primesN();
            long block=op.equals("squares")?p.squaresBlock():p.primesBlock();
            // Apenas o validador utiliza a formula fechada para quadrados.
            BigInteger expected=expected(op,n);
            for(int w:new int[]{1,2,4}) for(int m=0;m<3;m++) {
                String mode=m==0?"concurrent":"parallel";
                boolean affinity=m==2;
                int threads=m==0?1:p.threads();
                for(int rep=1;rep<=p.reps();rep++) {
                    System.out.printf("[%s] %s N=%d | %s | afinidade=%s | %d Workers | repeticao %d/%d%n",
                        p.name(),op,n,mode,affinity,w,rep,p.reps());
                    try {
                        int cloud=w==1?1:w/2, client=w==1?0:w/2;
                        HybridServer.Job job=new HybridServer.Job(op,mode,n,block,threads,cloud,client,affinity);
                        HybridClient.Result result=HybridClient.run(host,port,job);
                        if(!expected.toString().equals(result.value())||result.cloudNumbers()+result.clientNumbers()!=n)
                            throw new IOException("Resultado incorreto ou intervalo incompleto");
                        rows.add(new Row(p.name(),op,mode,affinity,w,threads,rep,n,block,result,""));
                    } catch(Exception e) {
                        System.err.println("Falha no cenario: "+e);
                        rows.add(new Row(p.name(),op,mode,affinity,w,threads,rep,n,block,null,e.toString()));
                    }
                    // Salva progresso a cada execucao, inclusive quando ha falha.
                    write(dir,rows);
                }
            }
        }
        return rows;
    }
    static BigInteger expected(String op,long n) {
        if(op.equals("squares")){
            BigInteger x=BigInteger.valueOf(n);
            return x.multiply(x.add(BigInteger.ONE)).multiply(x.multiply(BigInteger.TWO).add(BigInteger.ONE)).divide(BigInteger.valueOf(6));
        }
        long count=0;
        for(long i=2;i<=n;i++)if(RangeCalculator.isPrime(i))count++;
        return BigInteger.valueOf(count);
    }
    private static double median(double[] values) {
        if(values.length==0)return Double.NaN;
        Arrays.sort(values);
        return (values[(values.length-1)/2]+values[values.length/2])/2;
    }
    static double median(List<Row> rows) {
        return median(rows.stream().filter(r->r.result!=null).mapToDouble(r->r.result.seconds()).toArray());
    }
    static String number(double x){return Double.isFinite(x)?String.format(Locale.ROOT,"%.9f",x):"";}
    static String quote(String x){return "\""+x.replace("\"","\"\"")+"\"";}
    static void write(Path dir,List<Row> rows)throws IOException {
        Files.createDirectories(dir);
        String csv=csvFor(rows);
        Files.writeString(dir.resolve("resultados.csv"),csv);
        HybridDashboard.generate(dir.resolve("resultados.csv"),dir.resolve("resultados.html"));
    }
    static String csvFor(List<Row> rows) {
        StringBuilder c=new StringBuilder("operacao,modo,afinidade,workers,threads_por_worker,repeticao,N,bloco,tempo_s,mediana_s,speedup,eficiencia,resultado,blocos_vps,blocos_pc,numeros_vps,numeros_pc,status,tempo_calculo_critico_s,tempo_residual_s,perfil\n");
        for(Row r:rows){
            List<Row> peers=rows.stream().filter(x->x.profile.equals(r.profile())&&x.op.equals(r.op())&&x.workers==r.workers&&x.mode.equals(r.mode)&&x.affinity==r.affinity).toList();
            double med=median(peers);
            List<Row> bases=rows.stream().filter(x->x.profile.equals(r.profile())&&x.op.equals(r.op())&&x.workers==1&&x.mode.equals("concurrent")).toList();
            double base=median(bases);
            double sp=base/med;
            double eff=sp/(r.workers*r.threads);
            HybridClient.Result z=r.result;
            c.append(String.join(",",
                r.op,r.mode,Boolean.toString(r.affinity),""+r.workers,""+r.threads,""+r.rep,
                ""+r.n,""+r.block,z==null?"":number(z.seconds()),number(med),number(sp),number(eff),
                z==null?"":z.value(),z==null?"":""+z.cloudBlocks(),z==null?"":""+z.clientBlocks(),
                z==null?"":""+z.cloudNumbers(),z==null?"":""+z.clientNumbers(),
                quote(z==null?r.error:"OK"),
                z==null?"":number(z.criticalComputeSeconds()),z==null?"":number(z.residualSeconds()),quote(r.profile)))
                .append('\n');
        }
        return c.toString();
    }
    static void writeAll(Path root,List<Row> rows)throws IOException {
        Files.writeString(root.resolve("comparativo.csv"),csvFor(rows));
        HybridComparisonDashboard.generate(root.resolve("comparativo.csv"),root.resolve("comparativo.html"));
    }
    private static void open(Path report){
        try {if(java.awt.Desktop.isDesktopSupported())java.awt.Desktop.getDesktop().browse(report.toUri());}
        catch(Exception | java.awt.AWTError ignored){}
    }
}
