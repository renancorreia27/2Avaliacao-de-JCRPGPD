# Avaliação — Programação Paralela e Distribuída

Implementação dos exercícios 1 e 2 da avaliação de Programação Paralela e Distribuída, utilizando **Java, Sockets TCP e Fork/Join**.

## 1. Visão geral

O projeto implementa um sistema distribuído baseado na arquitetura Coordenador–Workers. O Coordenador distribui tarefas entre os trabalhadores por meio de conexões TCP, recebe os resultados parciais e calcula o resultado final.

Foram desenvolvidas duas estratégias de processamento:

- **Concorrente:** múltiplos Workers executam tarefas simultaneamente, realizando o processamento de seus blocos sequencialmente.
- **Paralela:** além da distribuição entre Workers, cada trabalhador divide seu processamento em subtarefas utilizando `ForkJoinPool`.

## 2. Exercício 1 — Soma dos quadrados

O objetivo é calcular a soma dos quadrados dos números inteiros de 1 até N:

<p align="center">
  <img src="https://latex.codecogs.com/svg.image?1%5E2%20%2B%202%5E2%20%2B%203%5E2%20%2B%20%5Ccdots%20%2B%20N%5E2" />
</p>

O cálculo é realizado por meio de laços de repetição, sem utilizar uma fórmula matemática fechada.

O Coordenador divide o intervalo em blocos e distribui as tarefas entre os Workers. Cada trabalhador calcula seu resultado parcial e o envia de volta ao Coordenador, que consolida os valores.

Foi utilizada a classe `BigInteger` para preservar a exatidão dos resultados que ultrapassam o limite dos tipos numéricos primitivos.

## 3. Exercício 2 — Contagem de números primos

O objetivo é contar quantos números primos existem no intervalo de 1 até N.

O Coordenador distribui dinamicamente blocos de números entre os Workers. Cada trabalhador verifica os números de seu intervalo e retorna a quantidade de primos encontrados.

A implementação também contempla tolerância a falhas: caso um Worker seja desconectado durante o processamento de um bloco, o Coordenador pode reenviar a tarefa para outro trabalhador disponível.

## 4. Tecnologias utilizadas

- **Java 17 ou superior:** implementação da aplicação.
- **Sockets TCP:** comunicação entre Coordenador e Workers.
- **ForkJoinPool:** divisão e execução de subtarefas paralelas.
- **BigInteger:** representação de resultados numéricos grandes.
- **PowerShell:** painel de execução e automação dos testes.

## 5. Estrutura do projeto

```text
socket/
├── src/
│   └── main/
│       └── java/
│           └── br/
│               └── edu/
│                   └── avaliacao/
│                       ├── Coordinator.java
│                       ├── Worker.java
│                       └── RangeCalculator.java
├── painel.ps1
├── run-local.sh
├── benchmark.sh
└── README.md
```

## 6. Requisitos

Antes de executar o projeto, é necessário ter instalado:

- JDK 17 ou superior.
- Windows com PowerShell, para utilizar o painel `painel.ps1`.

Verifique a instalação pelo terminal:

```powershell
java -version
javac -version
```

## 7. Como executar

Abra o PowerShell na pasta do projeto (`socket`) e execute:

```powershell
powershell -ExecutionPolicy Bypass -File .\painel.ps1
```

O painel realiza a compilação automaticamente e apresenta as seguintes opções:

1. Executar um exercício.
2. Executar benchmark comparativo.
0. Sair.

### Execução manual

Ao selecionar a opção 1, o painel solicitará:

1. Exercício desejado: soma dos quadrados ou contagem de primos.
2. Valor de N.
3. Estratégia: concorrente ou paralela.
4. Quantidade de Workers.
5. Tamanho dos blocos.
6. Número de threads internas por Worker, no modo paralelo.
7. Configuração de afinidade, no modo paralelo.

Os valores padrão são:

| Parâmetro | Valor padrão |
|---|---:|
| N | 1.000.000 |
| Workers | 2 |
| Tamanho do bloco | 50.000 |
| Threads internas | 4 |

A afinidade de processador é aplicada somente aos Workers e pode ser habilitada no modo paralelo.

### Benchmark comparativo

Ao selecionar a opção 2, o painel executa testes automatizados para os dois exercícios, comparando:

- Estratégia concorrente e paralela.
- 1, 2 e 4 Workers.
- Execução paralela com e sem afinidade de processador.

Cada cenário é executado repetidamente, e os tempos são consolidados por meio da mediana, reduzindo a influência de variações pontuais.

O resultado é apresentado em duas tabelas, uma para cada exercício, destacando a configuração com melhor desempenho.

## 8. Resultados de referência

Em um dos testes realizados, utilizando N = 1.000.000 e três repetições por cenário, foram obtidos os seguintes resultados:

| Exercício | Melhor configuração | Tempo mediano |
|---|---|---:|
| Soma dos quadrados | Concorrente, 1 Worker | 0,085777 s |
| Contagem de primos | Paralelo, 4 Workers, sem afinidade | 0,081717 s |

Os resultados demonstram que o desempenho depende da natureza da operação. O paralelismo apresentou vantagem na contagem de primos, enquanto a soma dos quadrados obteve melhor resultado na configuração concorrente.

Os tempos podem variar conforme o hardware, o ambiente de execução e a carga do sistema.

## 9. Observações

- O Coordenador e os Workers são iniciados automaticamente pelo painel.
- Os testes podem ser realizados na mesma máquina.
- A distribuição dinâmica permite que os Workers recebam novos blocos conforme concluem suas tarefas.
- Os resultados numéricos são conferidos ao final de cada execução.
- O benchmark não gera arquivos CSV; os resultados são apresentados diretamente no terminal.
