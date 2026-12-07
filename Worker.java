package br.edu.avaliacao;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.math.BigInteger;
import java.net.Socket;
import java.util.concurrent.ForkJoinPool;

/** Trabalhador TCP: recebe intervalos, calcula e devolve o resultado parcial. */
public final class Worker {
    private Worker() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3) {
            System.out.println("Uso: Worker <host-do-coordenador> <porta> [atraso-inicial-ms]");
            System.exit(1);
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        // Dá ao painel tempo para configurar a afinidade do processo antes
        // de o Worker se conectar e receber tarefas do Coordenador.
        long startupDelayMs = args.length == 3 ? Long.parseLong(args[2]) : 0L;
        if (startupDelayMs < 0 || startupDelayMs > 30000)
            throw new IllegalArgumentException("O atraso inicial deve estar entre 0 e 30000 ms.");
        if (startupDelayMs > 0) Thread.sleep(startupDelayMs);
        // O benchmark no Windows libera a conexão após configurar a afinidade.
        if (Boolean.getBoolean("benchmark.worker.awaitRelease") && System.in.read() == -1)
            throw new IllegalStateException("O benchmark não liberou o Worker.");
        try (Socket socket = new Socket(host, port);
             DataInputStream in = new DataInputStream(socket.getInputStream());
             DataOutputStream out = new DataOutputStream(socket.getOutputStream())) {
            socket.setTcpNoDelay(true);
            String[] config = in.readUTF().split("\\|", -1);
            if (config.length != 5 || !config[0].equals("CONFIG"))
                throw new IllegalStateException("Configuração recebida é inválida.");
            String operation = config[1];
            String mode = config[2];
            int parallelism = Integer.parseInt(config[3]);
            ForkJoinPool computePool = mode.equals("parallel")
                    ? new ForkJoinPool(parallelism) : null;
            System.out.printf("Conectado. Operação=%s, modo=%s, paralelismo=%d%n",
                    operation, mode, parallelism);
            try {
                while (true) {
                    out.writeUTF("READY");
                    out.flush();
                    String message = in.readUTF();
                    if (message.equals("DONE")) break;
                    String[] task = message.split("\\|", -1);
                    if (task.length != 4 || !task[0].equals("TASK"))
                        throw new IllegalStateException("Tarefa recebida é inválida: " + message);
                    long taskId = Long.parseLong(task[1]);
                    long start = Long.parseLong(task[2]);
                    long end = Long.parseLong(task[3]);
                    long taskStarted = System.nanoTime();
                    BigInteger result = RangeCalculator.calculate(operation, start, end, mode, computePool);
                    long elapsed = System.nanoTime() - taskStarted;
                    out.writeUTF("RESULT|" + taskId + "|" + result + "|" + elapsed);
                    out.flush();
                }
            } finally {
                if (computePool != null) computePool.shutdown();
            }
            System.out.println("Todas as tarefas recebidas foram concluídas.");
        }
    }
}
