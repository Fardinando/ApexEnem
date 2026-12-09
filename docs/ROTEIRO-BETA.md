# Roteiro do beta do ApexEnem

Do início do beta (**segunda, 14/12/2026**) até o **ENEM 2027**. O INEP ainda não publicou as datas. Pelo padrão dos últimos anos, a prova deve cair em **novembro de 2027**. Quando o edital sair (costuma ser entre março e maio), atualize as datas da fase 4.

## 1. De onde partimos: o teste com 50 alunos ao mesmo tempo

O teste foi feito em 09/12/2026 na versão atual (commit be15c09), com 50 alunos simulados usando o app ao mesmo tempo.

| Item | Resultado |
|---|---|
| Ações executadas | 188 de 188 deram certo |
| Pedidos recusados pelo servidor de IA (erro 429) | 0 |
| Questões entregues do banco pronto | 0,3 s (mediana) |
| Repertório já guardado em cache | 0,3 s |
| Ações que chamam a IA na hora | 43 a 48 s (mediana), até 110 s na correção de redação (pior 5%) |
| Banco noturno rodando no meio do pico | os alunos não ficaram parados (no máximo 3 tarefas de fundo por vez) |
| Tarefas de fundo perdidas | 0 (58 avisos de conclusão recebidos) |

**O que isso quer dizer:** 50 alunos aguentam bem. O gargalo é o tempo da IA gratuita, não o servidor. Na correção de redação, o aluno precisa de um aviso claro de que leva cerca de 1 minuto.

## 2. Antes de abrir para os testadores (esta semana)

- [ ] **Render:** fazer um novo deploy do serviço de IA. Sem isso, os avisos de "tarefa pronta" não chegam.
- [ ] **Vercel:** criar a variável `CRON_SECRET`, com um valor longo e aleatório. Sem ela, o banco de questões noturno e a limpeza da LGPD **não rodam** (agora isso é exigido por segurança).
- [ ] **Vercel:** criar `ADMIN_EMAILS` com o seu e-mail.
- [ ] **Vercel:** se existir `VITE_ALLOWED_EMAILS`, **apagar** e pôr a mesma lista em `ALLOWED_EMAILS`, que fica só no servidor. A versão `VITE_` deixava os e-mails dos testadores visíveis para qualquer pessoa no código do site.
- [ ] **Supabase:** ligar *Leaked password protection* (Authentication → Policies), que bloqueia senhas já vazadas.
- [ ] **Videoaulas:** criar o bucket na Backblaze B2 (grátis, sem cartão), gerar a chave e rodar o script no PC da RTX (passo a passo em `scripts/videos/README.md`). Na Vercel: `VIDEO_S3_ENDPOINT`, `VIDEO_S3_BUCKET`, `VIDEO_S3_KEY_ID`, `VIDEO_S3_SECRET`.
- [ ] Criar um formulário fixo (Google Forms ou Tally) com as perguntas da seção 4. Use um link só, que vale para o beta inteiro.
- [ ] Criar um grupo de avisos (WhatsApp ou Telegram) só para os testadores.
- [ ] **LGPD:** quem tem menos de 18 anos só responde pesquisa com o consentimento do responsável, que já é colhido no cadastro. Não pergunte nome completo, escola nem cidade nos formulários; o ID do app basta.

## 3. Rotina de toda semana

| Dia | O que fazer | Tempo |
|---|---|---|
| **Segunda** | Ver os números da semana anterior (seção 6) e anotar na planilha | 20 min |
| **Quarta** | Ler os relatos de erro e as denúncias, e corrigir o que for bloqueante | 1 h |
| **Sexta** | Mandar no grupo o link do formulário da semana (seção 4) | 5 min |
| **Domingo** | Ler as respostas e escolher **uma** melhoria para a semana seguinte | 30 min |

Regra: **uma melhoria por semana**, a mais pedida ou a que mais trava. Avise no grupo o que mudou ("vocês pediram X, está no ar"). Isso mantém as pessoas respondendo.

## 4. Perguntas de toda semana

Mande sempre as mesmas cinco, para comparar uma semana com a outra:

1. **De 0 a 10, quanto você indicaria o ApexEnem a um amigo que vai fazer o ENEM?**
2. Quantos dias você estudou pelo ApexEnem nesta semana? (0 a 7)
3. O que mais te ajudou nesta semana?
4. O que te irritou, travou ou demorou demais?
5. Se você pudesse mudar **uma** coisa, qual seria?

Depois das cinco, entra **uma** pergunta do tema do mês (seção 5).

## 5. Fases e perguntas do mês

### Fase 1: Primeiras impressões (14/12/2026 a 28/02/2027) | até 50 alunos

Objetivo: descobrir onde as pessoas se perdem e o que as faz voltar.

| Mês | Pergunta do mês |
|---|---|
| Dezembro | Na primeira vez que você abriu o app, ficou claro por onde começar? O que confundiu? |
| Janeiro | Você usou a correção de redação? A nota e os comentários pareceram justos? Por quê? |
| Fevereiro | As questões geradas pela IA estavam no nível do ENEM? Achou alguma questão errada? |

Para passar para a fase 2: pelo menos 40% dos alunos usando o app em 3 ou mais dias por semana, e nenhum erro bloqueante aberto.

### Fase 2: Hábito de estudo (01/03 a 31/05/2027) | até 150 alunos

Objetivo: o app virar parte da rotina. Convide mais testadores, de 25 em 25.

| Mês | Pergunta do mês |
|---|---|
| Março | Você assistiu alguma videoaula dos professores? As legendas ajudaram? Faltou algum assunto? |
| Abril | A aula montada com base nos seus erros acertou o que você precisava revisar? |
| Maio | As moedas fazem sentido para você? Alguma vez faltou moeda na hora em que precisava? |

Em março/abril, quando sair o edital do ENEM 2027: atualize as datas da fase 4 e ponha a contagem regressiva no app.

### Fase 3: Escala e lançamento (01/06 a 31/08/2027) | até 500 alunos

Objetivo: aguentar 500 alunos e preparar o lançamento aberto.

| Mês | Pergunta do mês |
|---|---|
| Junho | Você pagaria pelo ApexEnem? Quanto acha justo por mês? |
| Julho | Faça um simulado completo. O resultado em TRI bateu com o que você esperava? |
| Agosto | O que faria você trocar o seu cursinho ou app atual pelo ApexEnem? |

Antes de passar de 150 alunos:
- [ ] Repetir o teste de carga com 150 e com 500 alunos simulados (o script de teste está no histórico desta sessão).
- [ ] Revisar os limites gratuitos da seção 6. Com 500 alunos, a Groq gratuita (100 pedidos por dia) não dá conta sem o banco de questões.

### Fase 4: Reta final do ENEM (01/09/2027 até a prova)

Objetivo: o aluno chegar confiante na prova. **Não lançar recurso novo nesta fase**, só corrigir e deixar mais rápido.

| Mês | Pergunta do mês |
|---|---|
| Setembro | O que você ainda sente que não domina? O app está te ajudando nisso? |
| Outubro | Como está a sua ansiedade com a prova? O app ajuda ou atrapalha? |
| Novembro (depois da prova) | Caiu na prova algo que você estudou no ApexEnem? O que faltou? |

**Depois do ENEM:** mande uma pesquisa final (a nota real que o aluno espera, comparada com a nota do simulado) e peça depoimentos, com autorização. Para menores de idade, a autorização é do responsável.

## 6. Números para olhar toda segunda

| Número | Onde ver | Alerta se |
|---|---|---|
| Alunos ativos na semana (abriram o app pelo menos 1 dia) | Supabase: `activity_logs` | cair 20% de uma semana para outra |
| Nota de 0 a 10 (média da pergunta 1) | Formulário | média abaixo de 7 |
| Redações corrigidas | Supabase: `essay_corrections` | queda de 2 semanas seguidas |
| Erros no servidor | Vercel: *Logs → Errors* | qualquer erro repetido mais de 10 vezes |
| Banco de questões | Supabase: `question_bank` sem uso, por área | alguma área com menos de 20 |
| Armazenamento dos vídeos | Backblaze: *Caps & Alerts* | acima de 9 GB guardados ou saída perto de 3× o guardado |
| Supabase | Painel: *Usage* | banco acima de 400 MB (o plano gratuito vai até 500 MB) |
| Cota de IA | Render: logs com 429 | mais de 5 por dia |

## 7. Quando algo dá errado

- **Site fora do ar:** confira a Vercel (*Deployments*). Se o último deploy quebrou, use *Instant Rollback* para voltar ao anterior.
- **A IA não responde:** confira se o serviço do Render está de pé (o plano gratuito desliga quando fica parado). Avise no grupo.
- **Vídeo não toca:** confira as variáveis `VIDEO_S3_*` na Vercel e se o vídeo está com `published = true` na tabela `video_lessons`.
- **Denúncia de conteúdo ou de outro aluno:** responder em até 24 h. Se envolver um menor de idade, avise o responsável.
- **Vazamento de vídeo gravado da tela:** o nome e o ID na marca d'água mostram quem gravou. Suspenda a conta e guarde a prova.
