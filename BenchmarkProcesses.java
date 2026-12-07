package br.edu.avaliacao;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static br.edu.avaliacao.Benchmark.*;

final class BenchmarkProcesses {
    private static final Pattern PORT = Pattern.compile("trabalhador\\(es\\) em (\\d+)\\.\\.\\.");
    private static final Pattern RESULT = Pattern.compile("Resultado exato: (\\d+)");
    private static final Pattern TIME = Pattern.compile("Tempo total: (\\d+\\.\\d+) s");

    private BenchmarkProcesses() {}

    record Affinity(String linuxCpus, String windowsMask, String description) {
        static Affinity detect(boolean requested) throws IOException, InterruptedException {
            if (!requested) {
                return new Affinity("", "", "Afinidade desativada por parâmetro.");
            }
            String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
            if (os.contains("linux")) {
                String output;
                try {
                    output = command(List.of("taskset", "-pc", Long.toString(ProcessHandle.current().pid())));
                } catch (IOException error) {
                    return new Affinity("", "", "Afinidade indisponível. Não foi possível consultar taskset.");
                }
                String allowed = output.substring(output.lastIndexOf(':') + 1).strip();
                List<String> cpus = new ArrayList<>();
                for (String group : allowed.split(",")) {
                    String[] limits = group.split("-");
                    int first = Integer.parseInt(limits[0]);
                    int last = Integer.parseInt(limits[limits.length - 1]);
                    for (int cpu = first; cpu <= last && cpus.size() < 4; cpu++) {
                        cpus.add(Integer.toString(cpu));
                    }
                    if (cpus.size() == 4) break;
                }
                String list = String.join(",", cpus);
                return new Affinity(list, "", "Afinidade nos Workers: CPUs " + list + " (taskset).");
            }
            if (os.startsWith("windows")) {
                String mask = powerShell("""
                        $available = [long](Get-Process -Id $PID).ProcessorAffinity
                        $mask = 0L
                        $count = 0
                        for ($i = 0; $i -lt 64 -and $count -lt 4; $i++) {
                            $bit = 1L -shl $i
                            if ($available -band $bit) {
                                $mask = $mask -bor $bit
                                $count++
                            }
                        }
                        $mask
                        """);
                if (Long.parseLong(mask) == 0) {
                    throw new IOException("O Windows não informou CPUs elegíveis para afinidade.");
                }
                return new Affinity("", mask, "Afinidade nos Workers: máscara " + mask + " (Windows).");
            }
            return new Affinity("", "", "Afinidade indisponível neste sistema operacional.");
        }

        boolean enabled() {
            return !linuxCpus.isEmpty() || !windowsMask.isEmpty();
        }

        void releaseWindowsWorkers(List<Process> workers) throws IOException, InterruptedException {
            String pids = String.join(",", workers.stream().map(worker -> Long.toString(worker.pid())).toList());
            powerShell("""
                    $mask = [IntPtr][long]'%s'
                    foreach ($workerId in @(%s)) {
                        $worker = Get-Process -Id $workerId
                        $worker.ProcessorAffinity = $mask
                        $worker.Refresh()
                        if ($worker.ProcessorAffinity -ne $mask) {
                            throw "O Windows não confirmou a afinidade para o Worker $workerId."
                        }
                    }
                    """.formatted(windowsMask, pids));
            for (Process worker : workers) {
                try (var input = worker.getOutputStream()) {
                    input.write('\n');
                }
            }
        }
    }

    static Sample run(Operation operation, Scenario scenario, Config config, Affinity affinity)
            throws IOException, InterruptedException {
        Path directory = Files.createTempDirectory("avaliacao-benchmark-");
        Path coordinatorLog = directory.resolve("coordinator.log");
        List<Process> children = new ArrayList<>();
        List<Process> workers = new ArrayList<>();
        boolean pin = scenario.mode() == Mode.AFFINITY;
        boolean windowsGate = pin && !affinity.windowsMask().isEmpty();

        try {
            Process coordinator = start(javaCommand(false, "Coordinator", operation.id, scenario.mode().id,
                    Long.toString(config.n()), Integer.toString(scenario.workers()), Long.toString(config.block()),
                    "0", Integer.toString(scenario.threads())), coordinatorLog);
            children.add(coordinator);
            String port = awaitPort(coordinator, coordinatorLog);
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
            for (int i = 1; i <= scenario.workers(); i++) {
                List<String> command = new ArrayList<>();
                if (pin && !affinity.linuxCpus().isEmpty()) {
                    command.addAll(List.of("taskset", "-c", affinity.linuxCpus()));
                }
                command.addAll(javaCommand(windowsGate, "Worker", "127.0.0.1", port));
                Process worker = start(command, directory.resolve("worker-" + i + ".log"));
                children.add(worker);
                workers.add(worker);
            }

            if (windowsGate) affinity.releaseWindowsWorkers(workers);
            for (int i = 0; i < workers.size(); i++) {
                awaitSuccess(workers.get(i), deadline, directory.resolve("worker-" + (i + 1) + ".log"));
            }
            awaitSuccess(coordinator, deadline, coordinatorLog);
            String output = Files.readString(coordinatorLog);
            var result = RESULT.matcher(output);
            var time = TIME.matcher(output);
            if (!result.find() || !time.find()) {
                throw new IOException("O Coordenador não informou o resultado e o tempo.\n" + output);
            }
            double milliseconds = Double.parseDouble(time.group(1)) * 1000;
            if (milliseconds <= 0) throw new IOException("O Coordenador informou um tempo inválido.");
            return new Sample(milliseconds, new BigInteger(result.group(1)));
        } finally {
            for (Process child : children) {
                if (child.isAlive()) child.destroyForcibly();
            }
            for (Process child : children) child.waitFor();
            try (var files = Files.newDirectoryStream(directory)) {
                for (Path log : files) Files.delete(log);
            }
            Files.delete(directory);
        }
    }

    private static String awaitPort(Process coordinator, Path log) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (coordinator.isAlive() && System.nanoTime() < deadline) {
            var port = PORT.matcher(Files.readString(log));
            if (port.find()) return port.group(1);
            Thread.sleep(20);
        }
        throw new IOException("O Coordenador não abriu a porta em até 10 s.\n" + Files.readString(log));
    }

    private static void awaitSuccess(Process process, long deadline, Path log)
            throws IOException, InterruptedException {
        long remaining = Math.max(0, deadline - System.nanoTime());
        if (!process.waitFor(remaining, TimeUnit.NANOSECONDS)) {
            throw new IOException("Tempo limite de 2 min excedido (" + log.getFileName() + ").\n"
                    + Files.readString(log));
        }
        if (process.exitValue() != 0) {
            throw new IOException(log.getFileName() + " encerrou com código " + process.exitValue() + ".\n"
                    + Files.readString(log));
        }
    }

    private static List<String> javaCommand(boolean gate, String mainClass, String... args) {
        String java = ProcessHandle.current().info().command()
                .orElseGet(() -> Path.of(System.getProperty("java.home"), "bin", "java").toString());
        List<String> command = new ArrayList<>(List.of(java, "-Dfile.encoding=UTF-8",
                "-Duser.language=en", "-Duser.country=US"));
        if (gate) command.add("-Dbenchmark.worker.awaitRelease=true");
        command.addAll(List.of("-cp", System.getProperty("java.class.path"), "br.edu.avaliacao." + mainClass));
        command.addAll(List.of(args));
        return command;
    }

    private static Process start(List<String> command, Path log) throws IOException {
        return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    }

    private static String powerShell(String script) throws IOException, InterruptedException {
        String source = "$ErrorActionPreference = 'Stop'; " + script;
        String encoded = Base64.getEncoder().encodeToString(source.getBytes(StandardCharsets.UTF_16LE));
        return command(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded));
    }

    private static String command(List<String> arguments) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(arguments).redirectErrorStream(true).start();
        try {
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                throw new IOException("Tempo limite excedido no comando " + arguments.get(0));
            }
            String output = new String(process.getInputStream().readAllBytes()).strip();
            if (process.exitValue() != 0) {
                throw new IOException(arguments.get(0) + ": " + output);
            }
            return output;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }
}
