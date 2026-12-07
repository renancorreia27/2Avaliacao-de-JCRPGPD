package br.edu.avaliacao;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static java.math.BigInteger.ONE;
import static java.math.BigInteger.TWO;

/** Compara os processos reais do Coordenador e dos Workers em loopback. */
public final class Benchmark {
    private Benchmark() {}

    enum Operation {
        SQUARES("squares", "Soma dos quadrados"),
        PRIMES("primes", "Contagem de primos");

        final String id;
        final String label;

        Operation(String id, String label) {
            this.id = id;
            this.label = label;
        }

        BigInteger expected(long n) {
            if (this == PRIMES) {
                return RangeCalculator.calculate(id, 1, n, "concurrent", null);
            }
            BigInteger limit = BigInteger.valueOf(n);
            return limit.multiply(limit.add(ONE)).multiply(limit.multiply(TWO).add(ONE))
                    .divide(BigInteger.valueOf(6));
        }
    }

    enum Mode {
        CONCURRENT("concurrent", "Concorrente", "concurrent"),
        PARALLEL("parallel", "Paralelo", "parallel"),
        AFFINITY("parallel", "Paralelo + afinidade", "affinity");

        final String id;
        final String label;
        final String cssClass;

        Mode(String id, String label, String cssClass) {
            this.id = id;
            this.label = label;
            this.cssClass = cssClass;
        }
    }

    record Config(long n, long block, int threads, int repetitions, Path directory, boolean affinity) {}
    record Scenario(Mode mode, int workers, int threads) {
        int computeThreads() {
            return workers * threads;
        }
    }
    record Sample(double milliseconds, BigInteger result) {}
    record Summary(Scenario scenario, List<Sample> samples) {
        double median() {
            double[] times = samples.stream().mapToDouble(Sample::milliseconds).sorted().toArray();
            return (times[times.length / 2] + times[(times.length - 1) / 2]) / 2;
        }

        double speedup(double baseline) {
            return baseline / median();
        }

        double efficiency(double baseline) {
            return speedup(baseline) / scenario.computeThreads();
        }
    }

    record Exercise(Operation operation, BigInteger expected, List<Summary> summaries) {
        double baseline() {
            return summaries.get(0).median();
        }
    }

    public static void main(String[] args) {
        try {
            if (args.length == 1 && args[0].equals("--help")) {
                System.out.println("Uso: Benchmark [--sem-afinidade] [N [bloco [threads [repetições [diretório]]]]]");
                return;
            }

            Config config = parse(args);
            BenchmarkProcesses.Affinity affinity = BenchmarkProcesses.Affinity.detect(config.affinity());
            System.out.println(affinity.description());
            List<Scenario> scenarios = new ArrayList<>();
            for (Mode mode : Mode.values()) {
                if (mode == Mode.AFFINITY && !affinity.enabled()) continue;
                for (int workers : new int[] {1, 2, 4}) {
                    scenarios.add(new Scenario(mode, workers, mode == Mode.CONCURRENT ? 1 : config.threads()));
                }
            }

            List<Exercise> results = new ArrayList<>();
            OffsetDateTime started = OffsetDateTime.now();
            for (Operation operation : Operation.values()) {
                results.add(measure(operation, scenarios, config, affinity));
            }
            Files.createDirectories(config.directory());
            Path directory = Files.createTempDirectory(config.directory(), "execucao-");
            BenchmarkReport.write(directory, config, affinity.description(), started, results);
            System.out.println("Relatório HTML: " + directory.resolve("resultados.html").toAbsolutePath());
            System.out.println("Dados CSV: " + directory.resolve("resultados.csv").toAbsolutePath());
        } catch (Exception error) {
            System.err.println("Falha no benchmark: " + error.getMessage());
            System.exit(1);
        }
    }

    private static Config parse(String[] args) {
        List<String> values = new ArrayList<>(List.of(args));
        boolean disableAffinity = !values.isEmpty() && values.get(0).equals("--sem-afinidade");
        if (disableAffinity) values.remove(0);
        if (values.size() > 5) {
            throw new IllegalArgumentException("Use --help para consultar os parâmetros.");
        }
        long n = values.size() > 0 ? Long.parseLong(values.get(0)) : 1_000_000;
        long block = values.size() > 1 ? Long.parseLong(values.get(1)) : 50_000;
        int threads = values.size() > 2 ? Integer.parseInt(values.get(2)) : 4;
        int repetitions = values.size() > 3 ? Integer.parseInt(values.get(3)) : 3;
        Path directory = Path.of(values.size() > 4 ? values.get(4) : "benchmark-results");
        if (n < 1 || block < 1 || threads < 1 || threads > 32767 || repetitions < 1 || repetitions > 10) {
            throw new IllegalArgumentException("N e bloco devem ser positivos; threads de 1 a 32767 e repetições de 1 a 10.");
        }
        return new Config(n, block, threads, repetitions, directory, !disableAffinity);
    }

    private static Exercise measure(Operation operation, List<Scenario> scenarios, Config config,
                                    BenchmarkProcesses.Affinity affinity) throws Exception {
        BigInteger expected = operation.expected(config.n());
        List<Summary> summaries = scenarios.stream()
                .map(scenario -> new Summary(scenario, new ArrayList<>()))
                .toList();

        // Alterna o ponto de partida de cada rodada para variar a ordem dos cenários.
        for (int repetition = 0; repetition < config.repetitions(); repetition++) {
            for (int offset = 0; offset < summaries.size(); offset++) {
                Summary summary = summaries.get((offset + repetition) % summaries.size());
                Scenario scenario = summary.scenario();
                String label = "%s | %s | %d Worker(s) | repetição %d/%d".formatted(
                        operation.label, scenario.mode().label, scenario.workers(), repetition + 1, config.repetitions());
                try {
                    Sample sample = BenchmarkProcesses.run(operation, scenario, config, affinity);
                    if (!sample.result().equals(expected)) {
                        throw new IllegalStateException("resultado " + sample.result() + ", esperado " + expected);
                    }
                    summary.samples().add(sample);
                    System.out.printf(Locale.ROOT, "%s | %.3f ms%n", label, sample.milliseconds());
                } catch (Exception error) {
                    throw new IllegalStateException(label + ": " + error.getMessage(), error);
                }
            }
        }
        return new Exercise(operation, expected, summaries);
    }
}
