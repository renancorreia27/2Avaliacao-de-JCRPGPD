package br.edu.avaliacao;
import java.io.*;
import java.math.BigInteger;
import java.nio.file.*;
import java.util.concurrent.*;

/** One persistent calculation subprocess per logical Worker; no shell scripts needed. */
final class HybridCompute implements AutoCloseable {
    private final Process process;
    private final DataInputStream in;
    private final DataOutputStream out;
    HybridCompute(String mode,int threads,boolean affinity) throws Exception {
        String java = Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").startsWith("Windows")?"java.exe":"java").toString();
        process = new ProcessBuilder(java,"-cp",System.getProperty("java.class.path"),HybridCompute.class.getName(),mode,Integer.toString(threads)).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        in = new DataInputStream(process.getInputStream()); out = new DataOutputStream(process.getOutputStream());
        try {
            if (affinity) applyAffinity(process.pid());
            out.writeUTF("START"); out.flush();
            if (!in.readUTF().equals("READY")) throw new IOException("Worker nao iniciou");
        } catch(Exception e) { close(); throw e; }
    }
    private static void applyAffinity(long pid) throws Exception {
        boolean windows=System.getProperty("os.name").startsWith("Windows");
        String[] cmd;
        if(windows) {
            String script="$ErrorActionPreference='Stop'; $p=Get-Process -Id "+pid+"; $a=[long]$p.ProcessorAffinity; $m=[long]0; $c=0; for($i=0;$i -lt 64 -and $c -lt 4;$i++){ $b=[long]1 -shl $i; if(($a -band $b) -ne 0){$m=$m -bor $b;$c++}}; if($m -eq 0){throw 'Mascara vazia'}; $p.ProcessorAffinity=[IntPtr]$m; if([long]$p.ProcessorAffinity -ne $m){throw 'Afinidade nao confirmada'}";
            cmd=new String[]{"powershell.exe","-NoProfile","-NonInteractive","-Command",script};
        } else {
            String allowed=Files.readAllLines(Path.of("/proc/"+pid+"/status")).stream().filter(s->s.startsWith("Cpus_allowed_list:")).findFirst().orElseThrow().split(":",2)[1].trim();
            java.util.List<String> cpus=new java.util.ArrayList<>();
            for(String part:allowed.split(",")){String[] r=part.split("-"); int a=Integer.parseInt(r[0]),b=Integer.parseInt(r[r.length-1]);for(int i=a;i<=b && cpus.size()<4;i++)cpus.add(Integer.toString(i));if(cpus.size()==4)break;}
            cmd=new String[]{"taskset","-apc",String.join(",",cpus),Long.toString(pid)};
        }
        Process p=new ProcessBuilder(cmd).redirectErrorStream(true).start();
        if(!p.waitFor(15,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Timeout afinidade");}
        String log=new String(p.getInputStream().readAllBytes());
        if(p.exitValue()!=0)throw new IOException("Afinidade indisponivel: "+log.trim());
    }
    BigInteger calculate(String op,long start,long end) throws IOException {out.writeUTF(op);out.writeLong(start);out.writeLong(end);out.flush();return new BigInteger(in.readUTF());}
    public void close(){process.destroyForcibly();try{process.waitFor(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    public static void main(String[] args)throws Exception{
        DataInputStream in=new DataInputStream(System.in);DataOutputStream out=new DataOutputStream(System.out);
        if(!in.readUTF().equals("START"))return;
        ForkJoinPool pool=args[0].equals("parallel")?new ForkJoinPool(Integer.parseInt(args[1])):null;
        try{out.writeUTF("READY");out.flush();while(true){String op;try{op=in.readUTF();}catch(EOFException e){break;}long a=in.readLong(),b=in.readLong();out.writeUTF(RangeCalculator.calculate(op,a,b,args[0],pool).toString());out.flush();}}finally{if(pool!=null)pool.shutdownNow();}
    }
}
