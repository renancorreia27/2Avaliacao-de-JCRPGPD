package br.edu.avaliacao;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Servico permanente na VPS. Protocolo HYBRID4 inclui tempos de calculo por Worker. */
public final class HybridServer {
    static final int TIMEOUT=300000;
    record Job(String operation,String mode,long n,long block,int threads,int cloud,int client,boolean affinity) {
        void validate() {
            if(!Set.of("squares","primes").contains(operation)||!Set.of("parallel","concurrent").contains(mode)||
               n<2||n>10_000_000_000_000L||block<1||block>n||threads<1||threads>4||
               cloud<1||client<0||cloud+client>4||cloud>4||client>4||
               (n-1)/block+1<cloud+client || (affinity&&!mode.equals("parallel")))
                throw new IllegalArgumentException("Parametros invalidos: N ate 10^13, 1-4 Workers, 1-4 threads, minimo um bloco por Worker");
        }
        void write(DataOutputStream o)throws IOException {
            o.writeUTF(operation);o.writeUTF(mode);o.writeLong(n);o.writeLong(block);
            o.writeInt(threads);o.writeInt(cloud);o.writeInt(client);o.writeBoolean(affinity);
        }
        static Job read(DataInputStream i)throws IOException {
            return new Job(i.readUTF(),i.readUTF(),i.readLong(),i.readLong(),i.readInt(),i.readInt(),i.readInt(),i.readBoolean());
        }
    }
    record Block(long start,long end) {}
    static final class Queue {
        long next=1;final Job j;
        Queue(Job j){this.j=j;}
        synchronized Block take() {
            if(next>j.n) return null;
            long a=next, b=Math.min(j.n,a+j.block-1);
            next=b+1;
            return new Block(a,b);
        }
    }
    record Partial(BigInteger sum,long blocks,long numbers,long computeNanos) {
        static Partial zero(){return new Partial(BigInteger.ZERO,0,0,0);}
        Partial add(Block b,BigInteger value,long timeNanos) {
            return new Partial(sum.add(value),blocks+1,numbers+b.end-b.start+1,computeNanos+timeNanos);
        }
        Partial add(Partial p) {
            return new Partial(sum.add(p.sum),blocks+p.blocks,numbers+p.numbers,computeNanos+p.computeNanos);
        }
    }
    public static void main(String[] args)throws Exception {
        int port=args.length>0?Integer.parseInt(args[0]):5050;
        String bind=args.length>1?args[1]:"0.0.0.0";
        try(ServerSocket server=new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(bind,port));
            System.out.printf("Agente hibrido HYBRID4 ouvindo em %s:%d%n",bind,port);
            while(true) {
                try(Socket socket=server.accept()) {
                    socket.setSoTimeout(TIMEOUT);socket.setTcpNoDelay(true);handle(socket);
                } catch(Exception e) {System.err.println(e);}
            }
        }
    }
    static void handle(Socket socket)throws IOException {
        DataInputStream in=new DataInputStream(socket.getInputStream());
        DataOutputStream out=new DataOutputStream(socket.getOutputStream());
        List<HybridCompute> workers=new ArrayList<>();ExecutorService pool=null;
        try {
            if(!in.readUTF().equals("HYBRID4")) throw new IOException("Atualize cliente e agente para HYBRID4");
            Job j=Job.read(in);j.validate();
            for(int k=0;k<j.cloud;k++)workers.add(new HybridCompute(j.mode,j.threads,j.affinity));
            out.writeUTF("OK");out.flush();
            if(!in.readUTF().equals("READY"))throw new IOException("Cliente nao iniciou");
            Queue queue=new Queue(j);List<Block> first=new ArrayList<>();
            for(int k=0;k<j.cloud+j.client;k++)first.add(queue.take());
            pool=Executors.newFixedThreadPool(j.cloud);
            List<Future<Partial>> futures=new ArrayList<>();
            long begin=System.nanoTime();
            for(int k=0;k<j.cloud;k++) {
                HybridCompute worker=workers.get(k);Block initial=first.get(k);
                futures.add(pool.submit(()->{
                    Partial p=Partial.zero();
                    for(Block b=initial;b!=null;b=queue.take()) {
                        long start=System.nanoTime();
                        BigInteger value=worker.calculate(j.operation,b.start,b.end);
                        p=p.add(b,value,System.nanoTime()-start);
                    }
                    return p;
                }));
            }
            Partial remote=Partial.zero();
            long[] clientCompute=new long[j.client];
            List<Block> batch=new ArrayList<>(first.subList(j.cloud,first.size()));
            while(!batch.isEmpty()) {
                out.writeUTF("TASKS");out.writeInt(batch.size());
                for(Block b:batch){out.writeLong(b.start);out.writeLong(b.end);}
                out.flush();
                if(!in.readUTF().equals("RESULTS"))throw new IOException("Resposta invalida");
                for(int k=0;k<batch.size();k++) {
                    Block b=batch.get(k);
                    BigInteger value=new BigInteger(in.readUTF());
                    long duration=in.readLong();
                    if(value.signum()<0||duration<0)throw new IOException("Resultado ou duracao invalida");
                    remote=remote.add(b,value,duration);
                    clientCompute[k]+=duration;
                }
                batch.clear();
                for(int k=0;k<j.client;k++) {Block b=queue.take();if(b!=null)batch.add(b);}
            }
            Partial cloud=Partial.zero();long criticalNanos=0;
            for(Future<Partial> f:futures) {
                Partial p=f.get();cloud=cloud.add(p);
                criticalNanos=Math.max(criticalNanos,p.computeNanos);
            }
            for(long t:clientCompute)criticalNanos=Math.max(criticalNanos,t);
            if(cloud.numbers+remote.numbers!=j.n)throw new IOException("Intervalo incompleto");
            BigInteger total=cloud.sum.add(remote.sum);
            double totalSeconds=(System.nanoTime()-begin)/1e9;
            double criticalSeconds=criticalNanos/1e9;
            double residualSeconds=Math.max(0,totalSeconds-criticalSeconds);
            out.writeUTF("DONE");out.writeUTF(total.toString());
            out.writeDouble(totalSeconds);
            out.writeLong(cloud.blocks);out.writeLong(remote.blocks);
            out.writeLong(cloud.numbers);out.writeLong(remote.numbers);
            out.writeDouble(criticalSeconds);out.writeDouble(residualSeconds);out.flush();
            System.out.printf("%s %s N=%d VPS=%d PC=%d total=%.6fs critico=%.6fs%n",j.operation,j.mode,j.n,cloud.numbers,remote.numbers,totalSeconds,criticalSeconds);
        } catch(Exception e) {
            try{out.writeUTF("ERROR|"+e.getMessage());out.flush();}catch(IOException ignored){}
        } finally {
            if(pool!=null)pool.shutdownNow();
            for(HybridCompute worker:workers)worker.close();
        }
    }
}
