# Sistema híbrido — VPS + PC (JCRPGPD)

## Funcionamento

- O serviço `HybridServer` fica ativo na VPS, usando TCP 5050.
- O cliente Windows executa `iniciar-cliente.bat`, que compila os fontes utilizando o JDK portátil e abre o menu.
- O IP `132.226.87.110` e a porta `5050` estão predefinidos no cliente.
- O cliente solicita os trabalhos; o servidor e o PC processam os blocos. Não há token de aplicação.
- O protocolo é **HYBRID4**. Cliente e VPS precisam ser atualizados juntos uma única vez.

## Benchmark: submenu da opção 4

1. **Leve:** quadrados N=1.000.000 (bloco 50.000) e primos N=100.000 (bloco 5.000).
2. **Médio:** quadrados N=10.000.000 (bloco 500.000) e primos N=300.000 (bloco 15.000).
3. **Pesado:** quadrados N=100.000.000 (bloco 1.000.000) e primos N=1.000.000 (bloco 50.000).
4. **Personalizado:** escolha do exercício, N, bloco, threads e quantidade de repetições.
5. **Comparar todos:** executa leve, médio e pesado e gera um relatório consolidado.

Cada perfil testa 1, 2 e 4 Workers, nas estratégias concorrente, paralelo e paralelo com afinidade, com três repetições por padrão. O perfil personalizado permite de 1 a 10 repetições. Os dois exercícios usam N distintos nos perfis predefinidos, para que a contagem de primos continue prática.

## Relatórios

Exemplo para o comparativo completo:

```
benchmark-results/
  20261207-150000-123-comparativo/
    comparativo.html
    comparativo.csv
    leve/resultados.html
    leve/resultados.csv
    medio/resultados.html
    medio/resultados.csv
    pesado/resultados.html
    pesado/resultados.csv
```

O HTML é autônomo e em PT-BR. Os relatórios exibem mediana, gráficos por estratégia, speedup e distribuição VPS/PC. Os novos relatórios por perfil também incluem dois tempos:

- **Tempo total:** medido no coordenador, entre o início do processamento e o resultado final; inclui TCP e gerenciamento, mas não inicialização das JVMs.
- **Maior tempo acumulado de cálculo por Worker:** indicador do trabalho computacional no caminho crítico, incluindo a troca local com o subprocesso de cálculo.
- **Tempo residual:** tempo total menos o maior tempo acumulado de cálculo; inclui rede, filas, sincronização e overhead do coordenador. **Não é uma medida exata de latência e não deve ser descrito como tempo de rede.**

A comunicação TCP continua necessária para calcular de forma distribuída. Não é cientificamente correto simplesmente tirar uma latência estimada do tempo total e apresentar o resultado como desempenho real.

## Implantação na VPS (somente após atualizar os arquivos no GitHub)

```bash
cd ~/2-Avalia-o-de-JCRPGPD
git pull origin main
javac --release 17 -encoding UTF-8 -d out $(find src/main/java -name '*.java')
sudo systemctl restart jcrpgpd-agent
sudo systemctl status jcrpgpd-agent --no-pager -l
```

O serviço `jcrpgpd-agent` deve ficar habilitado para iniciar automaticamente; não é necessário executar comandos na VPS em cada benchmark.

## Windows

Baixe o projeto atualizado do GitHub e execute `iniciar-cliente.bat`. O inicializador compila os fontes usando o JDK 17+ portátil em `%USERPROFILE%\java`, sem precisar executar scripts PowerShell.

**Nota:** A porta TCP 5050 deve ser acessível apenas a máquinas autorizadas pelo firewall, pois o protocolo não possui autenticação nem criptografia.
