# Modo híbrido (VPS + PC)

Requer JDK 17 ou superior. O código original e o painel local foram preservados. O modo novo usa uma conexão TCP por solicitação, com menu e Worker no mesmo processo cliente. A VPS mantém um serviço em execução e calcula parte dos blocos usando RangeCalculator. Os blocos são distribuídos dinamicamente; um bloco inicial é reservado para cada lado.

## VPS

Execute `bash iniciar-vps.sh`. O servidor escuta em 0.0.0.0:5050 por padrão. Opcionalmente informe porta e endereço de bind como argumentos. Não execute o Coordinator original simultaneamente na mesma porta.

## Windows

Execute `iniciar-cliente.bat` (duplo clique ou pelo terminal). O inicializador procura Java em `%USERPROFILE%\java`, JAVA_HOME ou PATH. O ZIP inclui `out/` compilado para Java 17; não é necessário compilar no Windows. Também é possível executar `java -cp out br.edu.avaliacao.HybridClient`. O endereço padrão é 132.226.87.110:5050; argumentos opcionais permitem outro endereço e porta. Não há autenticação nem criptografia.

## Presets

1. Quadrados concorrente: N=1.000.000, bloco 50.000.
2. Quadrados paralelo: mesmos parâmetros, 4 threads por máquina.
3. Quadrados paralelo: N=10.000.000, bloco 500.000, 4 threads.
4. Comparação dos modos: N=10.000.000, bloco 500.000, 4 threads; uma execução por modo.
5. Primos paralelo: N=100.000, bloco 5.000, 4 threads.
6. Personalizado.

Resultados esperados: 333333833333500000 (1 milhão), 333333383333335000000 (10 milhões), 9592 primos. O cliente mostra a contribuição de ambas as máquinas.

## Limitações

Um pedido por vez; um Worker em cada máquina; até quatro threads por lado (VPS também limitada aos processadores disponíveis). N máximo de 100 milhões para quadrados e 10 milhões para primos, até 10000 blocos. Timeout de leitura de 120 segundos. Em caso de desconexão a solicitação falha; o modo híbrido não implementa reenvio ou recuperação de sessão. O modo híbrido não implementa afinidade de CPU; use o painel original para os testes de afinidade e de diferentes quantidades de Workers. O servidor confia no resultado parcial do cliente. Testado em loopback Linux; Windows e Oracle reais ainda precisam ser verificados.
