# Agente permanente e benchmark distribuido (HYBRID3)

Atualize cliente e servidor juntos. Porta TCP 5050, sem token, endereco padrao 132.226.87.110. Os dois lados executam Java 17 ou superior. Nao substitua os arquivos Benchmark*.java originais do repositorio: HybridBenchmark e um benchmark separado.

## VPS: configuracao inicial unica

Na pasta clonada, execute `mkdir -p out` e `javac --release 17 -encoding UTF-8 -d out $(find src/main/java -name '*.java')`. Encerre o agente antigo antes de ativar o novo. Para manter ativo apos fechar SSH, instale `jcrpgpd-agent.service` em `/etc/systemd/system/`, confira usuario e caminhos (padrao ubuntu e /home/ubuntu/2-Avalia-o-de-JCRPGPD), execute `sudo systemctl daemon-reload` e `sudo systemctl enable --now jcrpgpd-agent`. Para novas atualizacoes, compile e reinicie com `sudo systemctl restart jcrpgpd-agent`. Verifique `sudo systemctl status jcrpgpd-agent`. O agente atende um trabalho de cada vez. Sem autenticacao: permita apenas clientes conhecidos no firewall.

## Windows

Extraia o ZIP completo e abra `iniciar-cliente.bat` (classes ja compiladas). Opcao 4 roda o benchmark e gera HTML/CSV em benchmark-results. Sem digitar IP, porta ou token. Se o BAT estiver bloqueado, execute `& "$env:USERPROFILE\java\bin\java.exe" -cp out br.edu.avaliacao.HybridClient` no PowerShell da pasta.

## Metodologia

54 execucoes: 2 operacoes, 3 numeros de Workers (1, 2, 4), 3 modos (concorrente, paralelo, paralelo com afinidade), 3 repeticoes. Um Worker = VPS apenas (referencia); dois = 1 VPS + 1 PC; quatro = 2 VPS + 2 PC. Cada Worker e uma JVM separada; o calculo usa RangeCalculator e laços. O tempo inclui distribuicao, calculo e agregacao, exclui a inicializacao dos Workers. Os resultados sao validados; formula fechada apenas para verificacao dos quadrados. Afinidade limita a ate quatro CPUs permitidas por maquina, compartilhadas pelos Workers. Linux usa taskset; Windows usa PowerShell inline para aplicar e verificar a mascara. Falhas de afinidade aparecem no relatorio, nunca como testes bem-sucedidos. Speedup usa a mediana de 1 Worker concorrente na VPS; eficiencia divide speedup pelas threads de calculo configuradas. A distribuicao de blocos e dinamica na VPS e em lotes no cliente. N maximo 10^13; calculos grandes podem demorar e o timeout de socket e 5 minutos por leitura. Sem recuperacao automatica de falhas no modo hibrido: erro encerra o trabalho, agente permanece disponivel.
