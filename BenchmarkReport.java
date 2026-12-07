package br.edu.avaliacao;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.ToDoubleFunction;

import static br.edu.avaliacao.Benchmark.*;

final class BenchmarkReport {
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    private BenchmarkReport() {}

    static void write(Path directory, Config config, String affinity, OffsetDateTime started,
                      List<Exercise> results) throws IOException {
        writeCsv(directory.resolve("resultados.csv"), config, results);
        StringBuilder html = new StringBuilder();
        html.append("""
                <!doctype html>
                <html lang="pt-BR">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>Benchmark de processamento distribuído</title>
                  <style>
                """).append(STYLE).append("""
                  </style>
                </head>
                <body>
                  <header class="hero">
                    <div class="container">
                      <p class="context">Programação Paralela e Distribuída</p>
                      <h1>Benchmark de processamento distribuído</h1>
                      <p>Coordenador e Workers via TCP local · Java e Fork/Join</p>
                      <nav aria-label="Seções do relatório">
                        <a href="#squares">Soma dos quadrados</a>
                        <a href="#primes">Contagem de primos</a>
                        <a href="#metodologia">Metodologia</a>
                        <a class="download" href="resultados.csv" download>Baixar CSV</a>
                      </nav>
                    </div>
                  </header>
                  <main class="container">
                """);
        html.append("""
                    <dl class="settings">
                      <div><dt>Limite N</dt><dd>%s</dd></div>
                      <div><dt>Tamanho do bloco</dt><dd>%s</dd></div>
                      <div><dt>Threads por Worker paralelo</dt><dd>%s</dd></div>
                      <div><dt>Repetições por cenário</dt><dd>%s</dd></div>
                    </dl>
                """.formatted(number(config.n()), number(config.block()), number(config.threads()),
                number(config.repetitions())));
        for (Exercise exercise : results) {
            appendExercise(html, exercise);
        }
        html.append("""
                    <section id="metodologia" class="method">
                      <h2>Metodologia</h2>
                      <ul>
                        <li>Cada repetição inicia novas JVMs. O cronômetro do Coordenador começa com todos os
                            Workers conectados e inclui a distribuição dos blocos, o cálculo e a agregação.</li>
                        <li>O speedup divide a mediana de um Worker concorrente pela mediana do cenário.
                            A eficiência divide o speedup pelo número configurado de threads de cálculo
                            (Workers × threads por Worker), independentemente da quantidade de CPUs.</li>
                        <li>Cada execução foi conferida com a fórmula da soma dos quadrados ou com
                            uma contagem sequencial de primos. O CSV contém uma linha por repetição.</li>
                        <li>%s</li>
                      </ul>
                      <p class="machine">%s · Java %s · %d processadores lógicos visíveis à JVM · %s</p>
                    </section>
                  </main>
                </body>
                </html>
                """.formatted(escape(affinity),
                escape(System.getProperty("os.name") + " " + System.getProperty("os.arch")),
                escape(System.getProperty("java.version")), Runtime.getRuntime().availableProcessors(),
                started.format(DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm xxx", PT_BR))));
        Files.writeString(directory.resolve("resultados.html"), html);
    }

    private static void writeCsv(Path file, Config config, List<Exercise> results) throws IOException {
        try (var writer = Files.newBufferedWriter(file)) {
            writer.write("operacao,n,bloco,modo,workers,threads_por_worker,afinidade,repeticao,tempo_ms,"
                    + "mediana_ms,speedup,eficiencia_pct,resultado,resultado_validado\n");
            for (Exercise exercise : results) {
                for (Summary summary : exercise.summaries()) {
                    Scenario scenario = summary.scenario();
                    double baseline = exercise.baseline();
                    for (int i = 0; i < summary.samples().size(); i++) {
                        Sample sample = summary.samples().get(i);
                        writer.write(String.format(Locale.ROOT,
                                "%s,%d,%d,%s,%d,%d,%b,%d,%.3f,%.4f,%.6f,%.4f,%s,%b%n",
                                exercise.operation().id, config.n(), config.block(), scenario.mode().id,
                                scenario.workers(), scenario.threads(), scenario.mode() == Mode.AFFINITY,
                                i + 1, sample.milliseconds(), summary.median(), summary.speedup(baseline),
                                summary.efficiency(baseline) * 100, sample.result(),
                                sample.result().equals(exercise.expected())));
                    }
                }
            }
        }
    }

    private static void appendExercise(StringBuilder html, Exercise exercise) {
        List<Summary> summaries = exercise.summaries();
        Summary best = summaries.stream().min(Comparator.comparingDouble(Summary::median)).orElseThrow();
        Scenario fastest = best.scenario();
        double baseline = exercise.baseline();
        html.append("""
                  <section id="%s" class="exercise">
                    <h2>%s</h2>
                    <div class="highlights">
                      <div><span>Menor mediana</span><strong>%s ms</strong><small>%s · %d Worker(s)</small></div>
                      <div><span>Speedup da melhor configuração</span><strong>%s×</strong><small>Base de %s ms</small></div>
                      <div><span>Resultado validado</span><strong>%s</strong><small>Verificado em todas as repetições</small></div>
                    </div>
                    <ul class="legend" aria-label="Estratégias nos gráficos">
                      <li class="concurrent">C · Concorrente</li>
                      <li class="parallel">P · Paralelo</li>
                """.formatted(exercise.operation().id, exercise.operation().label, decimal(best.median(), 3),
                fastest.mode().label, fastest.workers(), decimal(best.speedup(baseline), 2), decimal(baseline, 3),
                number(exercise.expected())));
        if (summaries.stream().anyMatch(summary -> summary.scenario().mode() == Mode.AFFINITY)) {
            html.append("<li class=\"affinity\">A · Paralelo + afinidade</li>");
        }
        html.append("</ul><div class=\"charts\">");
        appendChart(html, "Tempo mediano", "ms", "Menor é melhor", summaries, Summary::median, 3);
        appendChart(html, "Speedup", "×", "Referência de 1×", summaries, summary -> summary.speedup(baseline), 2);
        appendChart(html, "Eficiência", "%", "Por thread de cálculo", summaries,
                summary -> summary.efficiency(baseline) * 100, 1);
        html.append("</div>");
        appendTable(html, exercise, best);
        html.append("</section>");
    }

    private static void appendChart(StringBuilder html, String title, String unit, String detail,
                                    List<Summary> summaries, ToDoubleFunction<Summary> metric, int digits) {
        double max = summaries.stream().mapToDouble(metric).max().orElseThrow();
        html.append("<div class=\"chart\"><h3>").append(title).append("</h3><p>").append(detail).append("</p><ul>");
        for (Summary summary : summaries) {
            Scenario scenario = summary.scenario();
            String code = switch (scenario.mode()) {
                case CONCURRENT -> "C";
                case PARALLEL -> "P";
                case AFFINITY -> "A";
            };
            double value = metric.applyAsDouble(summary);
            html.append("""
                    <li class="%s">
                      <span title="%s · %d Worker(s)">%s · %d W</span>
                      <span class="track" aria-hidden="true"><span style="width:%s%%"></span></span>
                      <strong>%s %s</strong>
                    </li>
                    """.formatted(scenario.mode().cssClass, scenario.mode().label, scenario.workers(), code,
                    scenario.workers(), String.format(Locale.ROOT, "%.3f", value * 100 / max),
                    decimal(value, digits), unit));
        }
        html.append("</ul></div>");
    }

    private static void appendTable(StringBuilder html, Exercise exercise, Summary best) {
        double baseline = exercise.baseline();
        html.append("""
                    <div class="table-wrap" tabindex="0">
                      <table>
                        <caption>Resultados por cenário</caption>
                        <thead><tr>
                          <th scope="col">Estratégia</th><th scope="col">Workers</th>
                          <th scope="col">Threads por Worker</th><th scope="col">Mediana (ms)</th>
                          <th scope="col">Mín. – máx. (ms)</th><th scope="col">Speedup</th><th scope="col">Eficiência</th>
                        </tr></thead>
                        <tbody>
                """);
        for (Summary summary : exercise.summaries()) {
            Scenario scenario = summary.scenario();
            var statistics = summary.samples().stream().mapToDouble(Sample::milliseconds).summaryStatistics();
            html.append("""
                    <tr%s><th scope="row">%s%s</th><td>%d</td><td>%d</td><td>%s</td>
                    <td>%s – %s</td><td>%s×</td><td>%s%%</td></tr>
                    """.formatted(summary == best ? " class=\"best\"" : "", scenario.mode().label,
                    summary == best ? "<small>Menor mediana</small>" : "", scenario.workers(), scenario.threads(),
                    decimal(summary.median(), 3), decimal(statistics.getMin(), 3), decimal(statistics.getMax(), 3),
                    decimal(summary.speedup(baseline), 2), decimal(summary.efficiency(baseline) * 100, 1)));
        }
        html.append("</tbody></table></div>");
    }

    private static String number(Number value) {
        return String.format(PT_BR, "%,d", value);
    }

    private static String decimal(double value, int digits) {
        return String.format(PT_BR, "%,." + digits + "f", value);
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static final String STYLE = """
            :root {
              color-scheme: dark;
              --background: #101522;
              --surface: #181f30;
              --border: #303b55;
              --text: #f1f4ff;
              --muted: #b4bed5;
              --accent: #67e8cb;
            }
            * { box-sizing: border-box; }
            body {
              margin: 0;
              background: var(--background);
              color: var(--text);
              font: 1rem/1.55 system-ui, sans-serif;
              font-variant-numeric: tabular-nums;
            }
            .container { width: min(1152px, calc(100% - 2.5rem)); margin-inline: auto; }
            .hero {
              padding: clamp(1.75rem, 4vw, 3.5rem) 0 1.75rem;
              background: radial-gradient(ellipse at top right, #263250, transparent 66%), #151d2b;
              border-bottom: 1px solid var(--border);
            }
            .hero p { margin: .7rem 0 0; color: var(--muted); }
            .hero .context { color: var(--accent); font-weight: 650; }
            h1, h2, h3 { line-height: 1.18; margin: 0; }
            h1 { font-size: clamp(2rem, 5vw, 3.25rem); letter-spacing: -.035em; max-width: 28ch; }
            h2 { font-size: clamp(1.55rem, 3vw, 2.15rem); letter-spacing: -.02em; }
            h3 { font-size: 1.05rem; }
            nav { display: flex; flex-wrap: wrap; gap: .55rem; margin-top: 1.5rem; }
            nav a {
              color: var(--text);
              text-decoration: none;
              padding: .45rem .7rem;
              border: 1px solid var(--border);
              border-radius: .45rem;
            }
            nav a:hover, nav a:focus-visible { border-color: var(--accent); }
            .download { background: var(--accent); border-color: var(--accent); color: #10221e; font-weight: 700; }
            .download:hover, .download:focus-visible { background: #a0f6e3; }
            .settings, .highlights, .charts { display: grid; gap: .8rem; }
            .settings { grid-template-columns: repeat(4, minmax(0, 1fr)); margin: 1.6rem 0 0; }
            .settings div, .highlights div, .chart, .method {
              background: var(--surface);
              border: 1px solid var(--border);
              border-radius: .75rem;
              padding: 1rem;
            }
            .settings dt, .highlights span, .highlights small, .chart p, .machine { color: var(--muted); }
            .settings dd { margin: .2rem 0 0; font-size: 1.2rem; font-weight: 700; }
            .exercise, .method { margin-block: 2.65rem; }
            .highlights { grid-template-columns: repeat(3, minmax(0, 1fr)); margin-top: 1rem; }
            .highlights strong { display: block; color: var(--accent); font-size: 1.5rem; overflow-wrap: anywhere; }
            .highlights small { display: block; }
            .legend, .chart ul { list-style: none; padding: 0; }
            .legend { display: flex; flex-wrap: wrap; gap: .45rem 1.2rem; margin-block: 1.35rem .65rem; }
            .legend li::before {
              content: "";
              background: var(--series);
              display: inline-block;
              width: .65rem;
              height: .65rem;
              border-radius: .15rem;
              margin-right: .4rem;
            }
            .concurrent { --series: #69debd; }
            .parallel { --series: #80b5ff; }
            .affinity { --series: #c8a2ff; }
            .charts { grid-template-columns: repeat(3, minmax(0, 1fr)); }
            .chart p { margin: .15rem 0 .75rem; font-size: .87rem; }
            .chart ul { margin: 0; }
            .chart li {
              display: grid;
              grid-template-columns: 3.2rem minmax(0, 1fr) 7rem;
              align-items: center;
              gap: .4rem;
              margin-top: .42rem;
              font-size: .85rem;
            }
            .chart li strong { text-align: right; }
            .chart li + li:nth-child(3n+1) { margin-top: .95rem; }
            .track { display: block; height: .48rem; background: var(--border); border-radius: .25rem; }
            .track span { display: block; height: 100%; background: var(--series); border-radius: inherit; }
            .table-wrap { overflow-x: auto; margin-top: 1.4rem; }
            table { width: 100%; border-collapse: collapse; }
            caption { padding-bottom: .6rem; text-align: left; font-weight: 700; }
            th, td { padding: .65rem .8rem; border-bottom: 1px solid var(--border); text-align: right; }
            th { font-weight: 650; }
            th:first-child { text-align: left; }
            thead { background: var(--surface); }
            tbody td { white-space: nowrap; }
            tr.best { background: #172e32; }
            tr.best small { display: block; color: var(--accent); font-weight: 600; }
            .method li + li { margin-top: .35rem; }
            .machine { margin-bottom: 0; overflow-wrap: anywhere; }
            :focus-visible { outline: 2px solid var(--accent); outline-offset: 3px; }
            @media (max-width: 760px) {
              .settings { grid-template-columns: repeat(2, minmax(0, 1fr)); }
              .charts { grid-template-columns: 1fr; }
            }
            @media (max-width: 520px) {
              .container { width: calc(100% - 1.5rem); }
              .highlights { grid-template-columns: 1fr; }
            }
            """;
}
