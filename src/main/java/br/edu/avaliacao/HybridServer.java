package br.edu.avaliacao;
import java.io.*;import java.math.BigInteger;import java.net.*;import java.util.*;import java.util.concurrent.*;
public final class HybridServer {
    static final int TIMEOUT=300000;
    record Job(String operation,String mode,long n,long block,int threads,int cloud,int client,boolean affinity){
        void validate(){if(!Set.of("squares","primes").contains(operation)||!Set.of("parallel","concurrent").contains(mode)||n<2||n>10_000_000_000_000L||block<1||block>n||threads<1||threads>4||cloud<1||client<0||cloud+client>4||cloud>4||client>4|| (n-1)/block+1<cloud+client|| (affinity&&!mode.equals("parallel")))throw new IllegalArgumentException("Parametros invalidos: N ate 10^13, 1-4 workers, 1-4 threads, ao menos um bloco por worker");}
        void write(DataOutputStream o)throws IOException{o.writeUTF(operation);o.writeUTF(mode);o.writeLong(n);o.writeLong(block);o.writeInt(threads);o.writeInt(cloud);o.writeInt(client);o.writeBoolean(affinity);}
        static Job read(DataInputStream i)throws IOException{return new Job(i.readUTF(),i.readUTF(),i.readLong(),i.readLong(),i.readInt(),i.readInt(),i.readInt(),i.readBoolean());}
    }
    record Block(long start,long end){}
    static final class Queue {long next=1;final Job j;Queue(Job j){this.j=j;} synchronized Block take(){if(next>j.n)return null;long a=next,b=Math.min(j.n,a+j.block-1);next=b+1;return new Block(a,b);}}
    record Partial(BigInteger sum,long blocks,long numbers){static Partial zero(){return new Partial(BigInteger.ZERO,0,0);}Partial add(Partial p){return new Partial(sum.add(p.sum),blocks+p.blocks,numbers+p.numbers);}Partial add(Block b,BigInteger s){return add(new Partial(s,1,b.end-b.start+1));}}
    public static void main(String[] args)throws Exception{int port=args.length>0?Integer.parseInt(args[0]):5050;String bind=args.length>1?args[1]:"0.0.0.0";try(ServerSocket server=new ServerSocket()){server.setReuseAddress(true);server.bind(new InetSocketAddress(bind,port));System.out.printf("Agente hibrido ouvindo em %s:%d%n",bind,port);while(true){try(Socket s=server.accept()){s.setSoTimeout(TIMEOUT);s.setTcpNoDelay(true);handle(s);}catch(Exception e){System.err.println(e);}}}}
    static void handle(Socket s)throws IOException{
        DataInputStream in=new DataInputStream(s.getInputStream());DataOutputStream out=new DataOutputStream(s.getOutputStream());List<HybridCompute> workers=new ArrayList<>();ExecutorService pool=null;
        try{if(!in.readUTF().equals("HYBRID3"))throw new IOException("Atualize cliente e agente");Job j=Job.read(in);j.validate();for(int k=0;k<j.cloud;k++)workers.add(new HybridCompute(j.mode,j.threads,j.affinity));out.writeUTF("OK");out.flush();if(!in.readUTF().equals("READY"))throw new IOException("Cliente nao iniciou");
            Queue q=new Queue(j);List<Block> initial=new ArrayList<>();for(int k=0;k<j.cloud+j.client;k++)initial.add(q.take());pool=Executors.newFixedThreadPool(j.cloud);List<Future<Partial>> futures=new ArrayList<>();long begin=System.nanoTime();
            for(int k=0;k<j.cloud;k++){HybridCompute w=workers.get(k);Block first=initial.get(k);futures.add(pool.submit(()->{Partial p=Partial.zero();for(Block b=first;b!=null;b=q.take())p=p.add(b,w.calculate(j.operation,b.start,b.end));return p;}));}
            Partial remote=Partial.zero();List<Block> batch=new ArrayList<>(initial.subList(j.cloud,initial.size()));while(!batch.isEmpty()){out.writeUTF("TASKS");out.writeInt(batch.size());for(Block b:batch){out.writeLong(b.start);out.writeLong(b.end);}out.flush();if(!in.readUTF().equals("RESULTS"))throw new IOException("Resposta invalida");for(Block b:batch){BigInteger v=new BigInteger(in.readUTF());if(v.signum()<0)throw new IOException("Resultado negativo");remote=remote.add(b,v);}batch.clear();for(int k=0;k<j.client;k++){Block b=q.take();if(b!=null)batch.add(b);}}
            Partial cloud=Partial.zero();for(Future<Partial> f:futures)cloud=cloud.add(f.get());if(cloud.numbers+remote.numbers!=j.n)throw new IOException("Intervalo incompleto");BigInteger total=cloud.sum.add(remote.sum);double time=(System.nanoTime()-begin)/1e9;out.writeUTF("DONE");out.writeUTF(total.toString());out.writeDouble(time);out.writeLong(cloud.blocks);out.writeLong(remote.blocks);out.writeLong(cloud.numbers);out.writeLong(remote.numbers);out.flush();System.out.printf("%s %s N=%d VPS=%d PC=%d %.6fs%n",j.operation,j.mode,j.n,cloud.numbers,remote.numbers,time);
        }catch(Exception e){out.writeUTF("ERROR|"+e.getMessage());out.flush();}finally{if(pool!=null)pool.shutdownNow();for(HybridCompute w:workers)w.close();}
    }
}
