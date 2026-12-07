# Painel interativo da avaliação - Windows PowerShell
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Compilar {
    Write-Host "`nCompilando projeto..." -ForegroundColor Cyan
    if (!(Test-Path "out")) { New-Item -ItemType Directory -Path "out" | Out-Null }
    & javac -encoding UTF-8 -d out src\main\java\br\edu\avaliacao\*.java
    if ($LASTEXITCODE -ne 0) { throw "Falha na compilação. Verifique o JDK e os arquivos Java." }
    Write-Host "Compilação concluída.`n" -ForegroundColor Green
}

function Obter-Mascara {
    $cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
    $logicos = [int]$cpu.NumberOfLogicalProcessors
    $limite = [Math]::Min(4, $logicos)
    # Máscara dos primeiros processadores lógicos permitidos (bits 0 até limite-1).
    return [long]([Math]::Pow(2, $limite) - 1)
}

function Executar-Cenario(
    [string]$operacao, [string]$modo, [long]$n,
    [int]$workers, [long]$bloco, [int]$paralelismo,
    [bool]$afinidade, [int]$porta = 5050, [bool]$mostrarSaida = $true
) {
    $stamp = [Guid]::NewGuid().ToString("N")
    $coordOut = Join-Path $env:TEMP "qg-coord-$stamp.out"
    $coordErr = Join-Path $env:TEMP "qg-coord-$stamp.err"
    $workerOut = @()
    $workerErr = @()
    $workerProcesses = @()
    $coord = $null

    try {
        $coordArgs = @("-cp", "out", "br.edu.avaliacao.Coordinator",
            $operacao, $modo, "$n", "$workers", "$bloco", "$porta", "$paralelismo")
        $coord = Start-Process -FilePath "java" -ArgumentList $coordArgs `
            -PassThru -NoNewWindow -RedirectStandardOutput $coordOut -RedirectStandardError $coordErr

        Start-Sleep -Milliseconds 500
        if ($coord.HasExited) { throw "O Coordenador encerrou antes de aceitar os Workers. $((Get-Content $coordErr -Raw -ErrorAction SilentlyContinue))" }

        for ($i = 1; $i -le $workers; $i++) {
            $wo = Join-Path $env:TEMP "qg-worker-$stamp-$i.out"
            $we = Join-Path $env:TEMP "qg-worker-$stamp-$i.err"
            $workerOut += $wo
            $workerErr += $we
            # O Worker aguarda antes de conectar, evitando que receba e conclua
            # tarefas antes de o painel conseguir configurar sua afinidade.
            $atrasoInicial = if ($afinidade) { 3000 } else { 0 }
            $wArgs = @("-cp", "out", "br.edu.avaliacao.Worker", "127.0.0.1", "$porta", "$atrasoInicial")
            $wp = Start-Process -FilePath "java" -ArgumentList $wArgs `
                -PassThru -NoNewWindow -RedirectStandardOutput $wo -RedirectStandardError $we
            $workerProcesses += $wp

            if ($afinidade) {
                $mask = Obter-Mascara
                try {
                    $wp.Refresh()
                    if ($wp.HasExited) { throw "O processo terminou antes da configuração." }
                    $wp.ProcessorAffinity = [IntPtr]$mask
                    $wp.Refresh()
                    if ([long]$wp.ProcessorAffinity -ne $mask) {
                        throw "O Windows não confirmou a máscara solicitada."
                    }
                } catch {
                    throw "Não foi possível aplicar/confirmar afinidade ao Worker $i. $($_.Exception.Message)"
                }
            }
        }

        foreach ($wp in $workerProcesses) { $wp.WaitForExit() }
        $coord.WaitForExit()
        # Atualiza o objeto retornado por Start-Process antes de consultar ExitCode.
        $coord.Refresh()

        $output = Get-Content $coordOut -Raw -ErrorAction SilentlyContinue
        $errorOutput = Get-Content $coordErr -Raw -ErrorAction SilentlyContinue
        $coordExitCode = $coord.ExitCode
        if (($null -ne $coordExitCode -and $coordExitCode -ne 0) -or $output -notmatch "Resultado exato:") {
            throw "Execução falhou.`n$errorOutput`n$output"
        }
        if ($mostrarSaida) { Write-Host $output }
        return $output
    }
    finally {
        foreach ($wp in $workerProcesses) {
            if (!$wp.HasExited) { Stop-Process -Id $wp.Id -Force -ErrorAction SilentlyContinue }
        }
        if ($coord -and !$coord.HasExited) { Stop-Process -Id $coord.Id -Force -ErrorAction SilentlyContinue }
        Remove-Item $coordOut,$coordErr -Force -ErrorAction SilentlyContinue
        Remove-Item $workerOut -Force -ErrorAction SilentlyContinue
        Remove-Item $workerErr -Force -ErrorAction SilentlyContinue
    }
}

function Ler-Long([string]$mensagem, [long]$padrao) {
    $v = Read-Host "$mensagem (padrão: $padrao)"
    if ([string]::IsNullOrWhiteSpace($v)) { return $padrao }
    $parsed = 0L
    if (![long]::TryParse($v, [ref]$parsed) -or $parsed -lt 1) { throw "Informe um inteiro positivo." }
    return $parsed
}

function Executar-Manual {
    Write-Host "`n=== NOVA EXECUÇÃO ===" -ForegroundColor Cyan
    Write-Host "1 - Soma dos quadrados"
    Write-Host "2 - Contagem de números primos"
    $op = Read-Host "Escolha o exercício"
    if ($op -notin @("1","2")) { throw "Opção inválida." }
    $operacao = if ($op -eq "1") { "squares" } else { "primes" }

    $n = Ler-Long "Valor de N" 1000000
    Write-Host "`n1 - Concorrente`n2 - Paralelo"
    $m = Read-Host "Estratégia"
    if ($m -notin @("1","2")) { throw "Estratégia inválida." }
    $modo = if ($m -eq "1") { "concurrent" } else { "parallel" }

    $workers = [int](Ler-Long "Quantidade de Workers" 2)
    $bloco = Ler-Long "Tamanho do bloco" 50000
    $par = 1
    $aff = $false
    if ($modo -eq "parallel") {
        $par = [int](Ler-Long "Threads internas por Worker" 4)
        Write-Host "`n1 - Sem afinidade`n2 - Com afinidade (apenas Workers)"
        $a = Read-Host "Afinidade"
        if ($a -notin @("1","2")) { throw "Opção de afinidade inválida." }
        $aff = $a -eq "2"
        if ($aff) {
            $mask = Obter-Mascara
            Write-Host ("Máscara aplicada a cada Worker: 0x{0:X}" -f $mask)
        }
    }
    [void](Executar-Cenario $operacao $modo $n $workers $bloco $par $aff)
}

function Executar-Benchmark {
    Write-Host "`n=== BENCHMARK AUTOMÁTICO ===" -ForegroundColor Cyan
    $n = Ler-Long "Valor de N para todos os testes" 1000000
    $bloco = Ler-Long "Tamanho do bloco" 50000
    $par = [int](Ler-Long "Threads internas por Worker" 4)
    $repeticoes = [int](Ler-Long "Repetições por cenário " 3)
    if ($repeticoes -lt 1 -or $repeticoes -gt 10) { throw "Escolha entre 1 e 10 repetições por cenário." }

    Write-Host "`nSerão comparados os dois exercícios, os modos concorrente/paralelo e 1, 2 e 4 Workers." -ForegroundColor Gray
    Write-Host "As execuções individuais ficarão ocultas; ao final, serão exibidas duas tabelas consolidadas." -ForegroundColor Gray
    $confirmar = Read-Host "Continuar? (S/N)"
    if ($confirmar -notin @("S","s")) { return }

    $linhas = @()
    $totalCenarios = 18
    $totalExecucoes = $totalCenarios * $repeticoes
    $execucaoAtual = 0

    foreach ($op in @("squares","primes")) {
        foreach ($modo in @("concurrent","parallel")) {
            foreach ($w in @(1,2,4)) {
                $affCases = if ($modo -eq "parallel") { @($false,$true) } else { @($false) }
                foreach ($aff in $affCases) {
                    $tempos = @()
                    $resultado = ""
                    for ($r = 1; $r -le $repeticoes; $r++) {
                        $execucaoAtual++
                        $opLabel = if ($op -eq "squares") { "Soma dos quadrados" } else { "Contagem de primos" }
                        $modoLabel = if ($modo -eq "parallel") { "Paralelo" } else { "Concorrente" }
                        $affLabel = if ($modo -eq "concurrent") { "N/A" } elseif ($aff) { "Sim" } else { "Não" }
                        $status = "$opLabel | $modoLabel | Workers=$w | Afinidade=$affLabel | Repetição $r/$repeticoes"
                        Write-Host "`rExecutando teste $execucaoAtual de $totalExecucoes..." -NoNewline

                        $saida = Executar-Cenario $op $modo $n $w $bloco $par $aff 5050 $false
                        if ($saida -match "Tempo total:\s*([\d,\.]+)\s*s") {
                            $tempoTexto = $Matches[1].Replace(",", ".")
                            $tempos += [double]::Parse($tempoTexto, [Globalization.CultureInfo]::InvariantCulture)
                        } else { throw "Não foi possível ler o tempo do Coordenador." }
                        if ($saida -match "Resultado exato:\s*(\d+)") { $resultado = $Matches[1] }
                    }

                    $ordenados = @($tempos | Sort-Object)
                    $meio = [int][Math]::Floor($ordenados.Count / 2)
                    if ($ordenados.Count % 2 -eq 1) {
                        $mediana = $ordenados[$meio]
                    } else {
                        $mediana = ($ordenados[$meio - 1] + $ordenados[$meio]) / 2
                    }

                    $linhas += [PSCustomObject]@{
                        Operacao = if ($op -eq "squares") { "Soma dos quadrados" } else { "Contagem de primos" }
                        Modo = if ($modo -eq "parallel") { "Paralelo" } else { "Concorrente" }
                        Workers = $w
                        Afinidade = if ($modo -eq "concurrent") { "N/A" } elseif ($aff) { "Sim" } else { "Não" }
                        Mediana_s = [Math]::Round($mediana, 6)
                        Resultado = $resultado
                    }
                }
            }
        }
    }
    Write-Host "`n`nBenchmark concluído. Exibindo resultados..." -ForegroundColor Green

    foreach ($operacao in @("Soma dos quadrados", "Contagem de primos")) {
        $dados = @($linhas | Where-Object { $_.Operacao -eq $operacao })
        $melhor = $dados | Sort-Object Mediana_s | Select-Object -First 1

        Write-Host "`n==============================================================" -ForegroundColor Cyan
        Write-Host "  $operacao" -ForegroundColor Cyan
        Write-Host "==============================================================" -ForegroundColor Cyan
        Write-Host ("{0,-14} {1,8} {2,12} {3,16}" -f "Estratégia", "Workers", "Afinidade", "Mediana (s)") -ForegroundColor White
        Write-Host ("{0,-14} {1,8} {2,12} {3,16}" -f ("-" * 14), ("-" * 8), ("-" * 12), ("-" * 16)) -ForegroundColor DarkGray

        foreach ($linha in $dados) {
            $texto = "{0,-14} {1,8} {2,12} {3,16:N6}" -f $linha.Modo, $linha.Workers, $linha.Afinidade, $linha.Mediana_s
            if ($linha -eq $melhor) {
                Write-Host $texto -ForegroundColor Green
            } elseif ($linha.Afinidade -eq "Sim") {
                Write-Host $texto -ForegroundColor Yellow
            } else {
                Write-Host $texto -ForegroundColor Gray
            }
        }

        $resultados = @($dados | Select-Object -ExpandProperty Resultado -Unique)
        if ($resultados.Count -eq 1) {
            Write-Host "`nResultado calculado: $($resultados[0])" -ForegroundColor Green
        } else {
            Write-Host "`nATENÇÃO: os resultados das execuções não coincidiram." -ForegroundColor Red
            Write-Host ($resultados -join " | ") -ForegroundColor Red
        }
        Write-Host ("Melhor tempo mediano: {0} s ({1}, {2} Worker(s), afinidade: {3})" -f $melhor.Mediana_s, $melhor.Modo, $melhor.Workers, $melhor.Afinidade) -ForegroundColor Green
    }

    Write-Host "`nBenchmark concluído." -ForegroundColor Cyan
}

try {
    Compilar
    while ($true) {
        Write-Host "`n========================================" -ForegroundColor Cyan
        Write-Host "     AVALIAÇÃO - SOCKETS TCP"
        Write-Host "========================================"
        Write-Host "1 - Executar um exercício"
        Write-Host "2 - Executar benchmark comparativo"
        Write-Host "0 - Sair"
        $opcao = Read-Host "Selecione uma opção"
        try {
            switch ($opcao) {
                "1" { Executar-Manual }
                "2" { Executar-Benchmark }
                "0" { return }
                default { Write-Host "Opção inválida." -ForegroundColor Red }
            }
        } catch {
            Write-Host "`nERRO: $($_.Exception.Message)" -ForegroundColor Red
        }
    }
} catch {
    Write-Host "`nERRO FATAL: $($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
