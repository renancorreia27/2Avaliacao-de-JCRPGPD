# Modo híbrido (VPS + PC)

Requer JDK 17 ou superior. O código original e o painel local foram preservados. O modo novo usa uma conexão TCP por solicitação, com menu e Worker no mesmo processo cliente. A VPS mantém um serviço em execução e calcula parte dos blocos usando RangeCalculator. Os blocos são distribuídos dinamicamente; um bloco inicial é reservado para cada lado.

## VPS

Extraia o ZIP numa pasta nova, entre nela e execute `bash iniciar-vps.sh`. Escolha um token aleatório de pelo menos 16 caracteres. O servidor escuta em 127.0.0.1:5050 por padrão. Para manter o processo ativo fora do SSH, utilize tmux (se instalado) ou configure systemd com um arquivo de ambiente protegido. Não coloque o token no repositório.

## Windows — recomendado

Em um PowerShell separado, abra um túnel: `ssh -N -L 5050:127.0.0.1:5050 ubuntu@132.226.87.110`. Mantenha o túnel aberto. Na pasta extraída do projeto, execute `powershell -ExecutionPolicy Bypass -File .\iniciar-cliente.ps1` e informe `127.0.0.1` e o token. O script detecta o JDK portátil em `%USERPROFILE%\java` caso javac não esteja no PATH.

## Windows — conexão direta (somente rede confiável/VPN)

Na VPS, execute `bash iniciar-vps.sh 5050 0.0.0.0`. No menu informe o IP da VPS. A porta deve estar restrita aos IPs autorizados. O protocolo TCP direto não criptografa o token ou os dados; prefira o túnel SSH. Não execute o Coordinator original simultaneamente na mesma porta.

## Teste

Escolha soma dos quadrados, N=1000000, bloco=50000, threads=4, modo paralelo. Resultado esperado: 333333833333500000. O cliente mostra quantos blocos e números cada máquina calculou. O menu de comparação roda uma execução concorrente e uma paralela (não é benchmark estatístico).

## Limitações

Um pedido por vez; um Worker em cada máquina; até quatro threads por lado (VPS também limitada aos processadores disponíveis). N máximo de 100 milhões para quadrados e 10 milhões para primos, até 10000 blocos. Timeout de leitura de 120 segundos. Em caso de desconexão a solicitação falha; o modo híbrido não implementa reenvio ou recuperação de sessão. O modo híbrido não implementa afinidade de CPU; use o painel original para os testes de afinidade e de diferentes quantidades de Workers. O servidor confia no resultado parcial do cliente autenticado. Testado em loopback Linux; Windows e Oracle reais ainda precisam ser verificados.
