# Videoaulas (Backblaze B2 agora, Cloudflare R2 depois)

Roda no **PC com a RTX 2060**: converte os vídeos, gera as legendas, envia ao armazenamento e cadastra no Supabase.
A imagem e o som dos vídeos não são editados. Muda só o formato: HLS 720p com os pedaços criptografados.

## Como fica a proteção

- O bucket é **privado**. O ApexEnem só entrega a playlist ao aluno logado, com links que expiram em 3 h.
- Cada vídeo tem uma **chave AES-128 própria**, guardada no Supabase (tabela `video_keys`) e entregue só a quem está logado. Link copiado ou arquivo baixado não toca sem ela.
- A **marca d'água** com o nome completo e o ID do aluno fica fixa, repetida em diagonal por todo o vídeo (também em tela cheia). Se alguém gravar a tela, ela aparece em qualquer recorte da gravação.
- Nada impede 100% uma gravação de tela. A marca d'água existe para identificar quem gravou.

## 1. Onde guardar os vídeos (uma vez)

Por enquanto: **Backblaze B2**. O plano grátis tem 10 GB e não pede cartão. Quando o cartão passar no Cloudflare, dá para trocar pelo R2: é só mudar as variáveis e reenviar (veja "Trocar para o R2" no fim).

1. Crie a conta em backblaze.com (*Sign up* → *B2 Cloud Storage*).
2. *Buckets → Create a Bucket*: nome **apexenem-videos**, **Private**, sem criptografia extra (os vídeos já vão criptografados).
3. Anote o **Endpoint** que aparece no bucket (algo como `s3.us-east-005.backblazeb2.com`).
4. No bucket, *CORS Rules* → *Share everything in this bucket with one origin* → `https://www.apexenem.com.br`. Se o site também abrir sem o www, use *Custom rules* e inclua as duas origens (métodos GET e HEAD).
5. No bucket, *Lifecycle Settings* → **Keep only the last version of the file**. Sem isso a B2 guarda as versões antigas de tudo que for reenviado, e elas contam nos 10 GB.
6. *Application Keys → Add a New Application Key*: acesso só ao bucket `apexenem-videos`, **Read and Write**. Anote o *keyID* e a *applicationKey*: a B2 só mostra uma vez.

## 2. No PC da RTX 2060 (uma vez)

```powershell
git clone <repositório do ApexEnem>
cd ApexEnem\scripts\videos
pip install faster-whisper boto3 requests
winget install Gyan.FFmpeg
```

O ffmpeg do winget já vem com NVENC (a codificação pela placa de vídeo). Confira:

```powershell
ffmpeg -hide_banner -encoders | findstr nvenc
```

Crie o arquivo `scripts\videos\.env`. Ele não vai para o git; nunca o envie para ninguém:

```
VIDEO_S3_ENDPOINT=https://s3.us-east-005.backblazeb2.com
VIDEO_S3_BUCKET=apexenem-videos
VIDEO_S3_KEY_ID=...
VIDEO_S3_SECRET=...
SUPABASE_URL=https://gdgpklevmomeozojaige.supabase.co
SUPABASE_SERVICE_ROLE_KEY=...
```

A `SUPABASE_SERVICE_ROLE_KEY` fica no painel do Supabase: *Project Settings → API keys → service_role*.

## 3. Rodar

Primeiro um teste com 2 vídeos:

```powershell
python preparar_videos.py --pasta "E:\ApexEnem" --saida "D:\apexenem-hls" --limite 2
```

Abra o ApexEnem, vá em **Aulas → Professores (vídeo)** e confira se as duas aulas tocam com legenda e marca d'água. Se estiver tudo certo, rode tudo:

```powershell
python preparar_videos.py --pasta "E:\ApexEnem" --saida "D:\apexenem-hls"
```

- O tamanho total fica dentro de `--orcamento-gb` (padrão 9 GB, para caber nos 10 GB grátis da B2). O script soma a duração de todos os vídeos e divide o orçamento entre eles; com bitrate baixo, ele usa 540p, que fica mais nítido que um 720p espremido. No R2, sem esse limite, use por exemplo `--orcamento-gb 25` para mais qualidade.
- Se parar no meio (queda de luz, por exemplo), rode o mesmo comando: ele continua de onde parou (`estado.json`).
- Os vídeos da pasta **Outros** entram **ocultos**, porque o classificador não reconheceu o assunto. Para mostrar um deles, mude `published` para `true` na tabela `video_lessons` do Supabase.
- As legendas são automáticas (Whisper large-v3). Vale revisar os termos de matemática. Para corrigir uma, edite o `pt.vtt` na pasta de saída e envie de novo.

## 4. Na Vercel (uma vez)

Adicione as mesmas variáveis em *Settings → Environment Variables* (Production): `VIDEO_S3_ENDPOINT`, `VIDEO_S3_BUCKET`, `VIDEO_S3_KEY_ID`, `VIDEO_S3_SECRET`. Depois faça um novo deploy.

## Custo esperado

B2 grátis: 10 GB guardados e saída grátis até 3 vezes o que está guardado por mês (cerca de 30 GB). Dá para o beta. Com muitos alunos vendo vídeo, a saída passa disso e a B2 cobra US$ 0,01 por GB: é a hora de ir para o R2, que não cobra saída.

## Trocar para o R2 (quando o cartão passar)

1. Ative o R2, crie o bucket `apexenem-videos` (privado) e um token *Object Read & Write*.
2. No `.env` e na Vercel, troque os valores: `VIDEO_S3_ENDPOINT=https://<id da conta>.r2.cloudflarestorage.com`, `VIDEO_S3_KEY_ID` e `VIDEO_S3_SECRET` do token do R2.
3. Rode o script de novo apontando para a mesma `--saida`. Ele reaproveita o que já converteu; apague o `estado.json` para forçar o reenvio.
