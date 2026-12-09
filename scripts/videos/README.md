# Videoaulas no Cloudflare R2

Roda no **PC com a RTX 2060**: converte os vídeos, gera as legendas, envia ao R2 e cadastra no Supabase.
A imagem e o som dos vídeos não são editados. Muda só o formato: HLS 720p com os pedaços criptografados.

## Como fica a proteção

- O bucket do R2 é **privado**. O ApexEnem só entrega a playlist ao aluno logado, com links que expiram em 3 h.
- Cada vídeo tem uma **chave AES-128 própria**, guardada no Supabase (tabela `video_keys`) e entregue só a quem está logado. Link copiado ou arquivo baixado não toca sem ela.
- A **marca d'água** com o nome completo e o ID do aluno fica por cima do player e muda de lugar a cada 15 s. Se alguém gravar a tela, ela aparece na gravação.
- Nada impede 100% uma gravação de tela. A marca d'água existe para identificar quem gravou.

## 1. No painel do Cloudflare (uma vez)

1. **R2**: ative o R2 em *Storage & databases → R2 Object Storage*. Ele pede um cartão, mesmo usando só a parte grátis (10 GB e tráfego de saída sem custo).
2. Crie o bucket **`apexenem-videos`**. Ele já nasce privado: **não** ative "Public access".
3. Em *R2 → Manage API tokens*, crie um token com a permissão **Admin Read & Write**, limitado ao bucket `apexenem-videos`. Anote o *Access Key ID* e o *Secret Access Key*: o Cloudflare só mostra uma vez.
4. Se preferir um token só com *Object Read & Write*, configure o CORS à mão no bucket (*Settings → CORS policy*):

```json
[{ "AllowedOrigins": ["https://www.apexenem.com.br", "https://apexenem.com.br"], "AllowedMethods": ["GET", "HEAD"], "AllowedHeaders": ["*"], "MaxAgeSeconds": 86400 }]
```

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
R2_ACCOUNT_ID=daa05fe2c50f9f7fea98fe02e97e9f04
R2_BUCKET=apexenem-videos
R2_ACCESS_KEY_ID=...
R2_SECRET_ACCESS_KEY=...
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

- Se parar no meio (queda de luz, por exemplo), rode o mesmo comando: ele continua de onde parou (`estado.json`).
- Os vídeos da pasta **Outros** entram **ocultos**, porque o classificador não reconheceu o assunto. Para mostrar um deles, mude `published` para `true` na tabela `video_lessons` do Supabase.
- As legendas são automáticas (Whisper large-v3). Vale revisar os termos de matemática. Para corrigir uma, edite o `pt.vtt` na pasta de saída e envie de novo.

## 4. Na Vercel (uma vez)

Adicione as mesmas variáveis em *Settings → Environment Variables* (Production): `R2_ACCOUNT_ID`, `R2_BUCKET`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`. Depois faça um novo deploy.

## Custo esperado

O R2 não cobra pelo tráfego de saída. O plano grátis cobre 10 GB guardados e 10 milhões de leituras por mês. Os 961 minutos em 720p devem dar uns 10 GB. Acima disso, cada GB a mais custa US$ 0,015 por mês.
