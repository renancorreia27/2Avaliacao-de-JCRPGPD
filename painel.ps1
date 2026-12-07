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
    Write-Host "O benchmark gera um relatório HTML e um arquivo CSV." -ForegroundColor Gray
    $confirmar = Read-Host "Continuar? (S/N)"
    if ($confirmar -ne "S") { return }

    & java -cp out br.edu.avaliacao.Benchmark "$n" "$bloco" "$par" "$repeticoes"
    if ($LASTEXITCODE -ne 0) { throw "Consulte a mensagem de falha do benchmark." }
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
