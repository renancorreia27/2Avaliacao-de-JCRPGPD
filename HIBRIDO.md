# Modo híbrido (VPS + PC)

Requer JDK 17 ou superior. O código original e o painel local foram preservados. O modo novo usa uma conexão TCP por solicitação, com menu e Worker no mesmo processo cliente. A VPS mantém um serviço em execução e calcula parte dos blocos usando RangeCalculator. Os blocos são distribuídos dinamicamente; um bloco inicial é reservado para cada lado.

## VPS

Execute `bash iniciar-vps.sh`. O servidor escuta em 0.0.0.0:5050 por padrão. Opcionalmente informe porta e endereço de bind como argumentos. Não execute o Coordinator original simultaneamente na mesma porta.

## Windows

Na pasta do projeto execute `powershell -ExecutionPolicy Bypass -File .\iniciar-cliente.ps1`. Informe o IP da VPS e a porta (Enter para 5050). O script detecta o JDK portátil em `%USERPROFILE%\java` caso javac não esteja no PATH. Não há autenticação nem criptografia; qualquer cliente com acesso à porta pode enviar pedidos.

## Teste

Escolha soma dos quadrados, N=1000000, bloco=50000, threads=4, modo paralelo. Resultado esperado: 333333833333500000. O cliente mostra quantos blocos e números cada máquina calculou. O menu de comparação roda uma execução concorrente e uma paralela (não é benchmark estatístico).

## Limitações

Um pedido por vez; um Worker em cada máquina; até quatro threads por lado (VPS também limitada aos processadores disponíveis). N máximo de 100 milhões para quadrados e 10 milhões para primos, até 10000 blocos. Timeout de leitura de 120 segundos. Em caso de desconexão a solicitação falha; o modo híbrido não implementa reenvio ou recuperação de sessão. O modo híbrido não implementa afinidade de CPU; use o painel original para os testes de afinidade e de diferentes quantidades de Workers. O servidor confia no resultado parcial do cliente. Testado em loopback Linux; Windows e Oracle reais ainda precisam ser verificados.
