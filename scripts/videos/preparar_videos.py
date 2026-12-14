"""
Prepara as videoaulas do ApexEnem para o Cloudflare R2.

Para cada .mp4 da pasta:
  1. converte para HLS 720p (pedaços de 6 s criptografados com AES-128, chave
     própria por vídeo). A imagem e o som não são editados, só o formato.
  2. gera legenda em português (.vtt) com faster-whisper large-v3 na GPU.
  3. envia os pedaços, a playlist e a legenda ao bucket PRIVADO do R2.
     A chave NÃO vai para o R2: vai para a tabela video_keys do Supabase.
  4. cadastra a aula na tabela video_lessons.

Retoma de onde parou: o progresso fica em <saida>/estado.json.

Uso (no PC com a RTX 2060):
  python preparar_videos.py --pasta "E:\\ApexEnem" --saida "D:\\apexenem-hls"
Veja README.md nesta pasta.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import unicodedata
from pathlib import Path

AREAS = {
    "matematica": ("Matemática", None),
    "natureza-biologia": ("Natureza", "Biologia"),
    "natureza-fisica": ("Natureza", "Física"),
    "natureza-quimica": ("Natureza", "Química"),
    "humanas": ("Humanas", None),
    "linguagens": ("Linguagens", None),
}
PROMPT_LEGENDA = (
    "Aula de matemática para o ENEM. Termos: Enem, função do primeiro grau, função do segundo grau, "
    "porcentagem, razão e proporção, juros compostos, probabilidade, análise combinatória, geometria, "
    "trigonometria, logaritmo, raiz quadrada, conjuntos, estatística, média, mediana, moda."
)


def carregar_env(arquivo: Path) -> None:
    if not arquivo.exists():
        return
    for linha in arquivo.read_text(encoding="utf-8").splitlines():
        linha = linha.strip()
        if not linha or linha.startswith("#") or "=" not in linha:
            continue
        k, v = linha.split("=", 1)
        os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))


def slug(texto: str) -> str:
    t = unicodedata.normalize("NFKD", texto).encode("ascii", "ignore").decode()
    t = re.sub(r"[^a-zA-Z0-9]+", "-", t).strip("-").lower()
    return t[:70] or "video"


def titulo_de(arquivo: Path) -> str:
    t = re.sub(r"^\s*aula\s*-\s*", "", arquivo.stem, flags=re.I)
    t = re.sub(r"\s*\(\d+\)\s*$", "", t)
    return t.strip() or arquivo.stem


# Assunto com acento a partir do sufixo do nome do arquivo ("Aula 01 - Funcao de Primeiro Grau").
ASSUNTOS = {
    "analise combinatoria": "Análise Combinatória", "estatistica": "Estatística",
    "funcao de primeiro grau": "Função do 1º Grau", "funcao de segundo grau": "Função do 2º Grau",
    "funcao exponencial": "Função Exponencial", "geometria analitica": "Geometria Analítica",
    "matematica financeira": "Matemática Financeira", "matematica geral": "Matemática Geral",
    "mmc e trabalho em grupo": "MMC e MDC", "progressao aritmetica": "Progressão Aritmética",
    "radiciacao e potenciacao": "Radiciação e Potenciação", "razao e proporcao": "Razão e Proporção",
    "ondulatoria e som": "Ondulatória e Som", "reproducao": "Reprodução",
}


def assunto_de(arquivo: Path) -> str | None:
    t = titulo_de(arquivo)
    if " - " not in t:
        return None
    sufixo = t.rsplit(" - ", 1)[1].strip()
    chave = unicodedata.normalize("NFKD", sufixo).encode("ascii", "ignore").decode().lower()
    return ASSUNTOS.get(chave, sufixo)


def divulgacao(arquivo: Path) -> bool:
    """Vídeos de divulgação do curso do professor: não entram no ApexEnem."""
    nome = unicodedata.normalize("NFKD", arquivo.stem).encode("ascii", "ignore").decode().lower()
    return "apresentacao do curso" in nome


def duracao(ffprobe: str, arquivo: Path) -> float:
    out = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(arquivo)],
        capture_output=True, text=True, check=True,
    ).stdout.strip()
    return float(out or 0)


def altura(ffprobe: str, arquivo: Path) -> int:
    out = subprocess.run(
        [ffprobe, "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=height", "-of", "csv=p=0", str(arquivo)],
        capture_output=True, text=True,
    ).stdout.strip()
    try:
        return int(out.splitlines()[0])
    except (ValueError, IndexError):
        return 720


AUDIO_KBPS = 64  # fala: AAC mono 64k basta


def kbps_origem(ffprobe: str, arquivo: Path) -> int:
    out = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "format=bit_rate", "-of", "csv=p=0", str(arquivo)],
        capture_output=True, text=True,
    ).stdout.strip()
    try:
        return int(out.splitlines()[0]) // 1000
    except (ValueError, IndexError):
        return 0


def kbps_do_orcamento(ffprobe: str, videos: list[Path], orcamento_gb: float) -> int:
    """Bitrate de vídeo (kbps) para que todos os vídeos juntos caibam no orçamento."""
    total_s = sum(duracao(ffprobe, v) for v in videos)
    if total_s <= 0:
        return 1200
    # 12% de folga para o contêiner MPEG-TS dos pedaços HLS
    kbps = int(orcamento_gb * 8_000_000 * 0.88 / total_s) - AUDIO_KBPS
    print(f"{len(videos)} vídeos, {total_s / 3600:.1f} h no total. Orçamento de {orcamento_gb:g} GB "
          f"-> vídeo a {kbps} kbps.")
    if kbps < 250:
        sys.exit("O orçamento não comporta todos os vídeos com qualidade aceitável. "
                 "Aumente --orcamento-gb ou processe menos vídeos.")
    return min(kbps, 2500)


def converter_hls(ffmpeg: str, ffprobe: str, origem: Path, destino: Path, chave: bytes, kbps: int) -> None:
    if destino.exists():
        shutil.rmtree(destino)
    destino.mkdir(parents=True)
    chave_arq = destino.parent / f"{destino.name}.key"  # fora da pasta que vai para o R2
    chave_arq.write_bytes(chave)
    info = destino.parent / f"{destino.name}.keyinfo"
    info.write_text(f"key\n{chave_arq}\n", encoding="utf-8")
    # Nunca gastar mais que o original; com pouco bitrate, 540p fica mais nítido que 720p.
    origem_kbps = kbps_origem(ffprobe, origem)
    if origem_kbps:
        kbps = max(150, min(kbps, origem_kbps - AUDIO_KBPS))
    alvo = 540 if kbps < 700 else 720
    escala = ["-vf", f"scale=-2:{alvo}"] if altura(ffprobe, origem) > alvo else []
    base = [ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-i", str(origem), *escala]
    taxa = ["-b:v", f"{kbps}k", "-maxrate", f"{int(kbps * 1.5)}k", "-bufsize", f"{kbps * 2}k"]
    saida = [
        "-c:a", "aac", "-b:a", f"{AUDIO_KBPS}k", "-ac", "1",
        "-hls_time", "6", "-hls_playlist_type", "vod",
        "-hls_key_info_file", str(info),
        "-hls_segment_filename", str(destino / "seg_%04d.ts"),
        str(destino / "index.m3u8"),
    ]
    nvenc = ["-c:v", "h264_nvenc", "-preset", "p6", "-tune", "hq", "-rc", "vbr", "-multipass", "fullres",
             *taxa, "-g", "180"]
    cpu = ["-c:v", "libx264", "-preset", "medium", *taxa, "-g", "180"]
    r = subprocess.run(base + nvenc + saida)
    if r.returncode != 0:
        print("    NVENC falhou, usando CPU (mais lento)")
        subprocess.run(base + cpu + saida, check=True)
    info.unlink(missing_ok=True)


def tempo_vtt(s: float) -> str:
    h, rest = divmod(s, 3600)
    m, sec = divmod(rest, 60)
    return f"{int(h):02d}:{int(m):02d}:{sec:06.3f}"


def quebrar(texto: str, largura: int = 42) -> str:
    palavras, linhas, atual = texto.split(), [], ""
    for p in palavras:
        if len(atual) + len(p) + 1 > largura and atual:
            linhas.append(atual)
            atual = p
        else:
            atual = f"{atual} {p}".strip()
    if atual:
        linhas.append(atual)
    return "\n".join(linhas[:2]) if len(linhas) <= 2 else "\n".join([" ".join(linhas[: len(linhas) // 2]), " ".join(linhas[len(linhas) // 2:])])


_modelo = None


def audio_16k(ffmpeg: str, origem: Path):
    """Áudio mono 16 kHz em float32, decodificado pelo ffmpeg (evita o PyAV do faster-whisper)."""
    import numpy as np
    bruto = subprocess.run(
        [ffmpeg, "-nostdin", "-v", "error", "-i", str(origem), "-vn", "-ac", "1", "-ar", "16000", "-f", "s16le", "-"],
        check=True, stdout=subprocess.PIPE,
    ).stdout
    return np.frombuffer(bruto, np.int16).astype(np.float32) / 32768.0


def dlls_cuda() -> None:
    """No Windows, mostra ao Python as DLLs do CUDA instaladas pelo pip (nvidia-cublas-cu12, nvidia-cudnn-cu12)."""
    if os.name != "nt":
        return
    import site
    bases = [Path(p) / "nvidia" for p in site.getsitepackages() + [site.getusersitepackages()]]
    pastas = [b for base in bases if base.is_dir() for b in base.glob("*/bin") if b.is_dir()]
    for pasta in pastas:
        os.add_dll_directory(str(pasta))
        os.environ["PATH"] = str(pasta) + os.pathsep + os.environ.get("PATH", "")
    if not any((p / "cublas64_12.dll").exists() for p in pastas):
        sys.exit("Faltam as DLLs do CUDA. Rode: pip install nvidia-cublas-cu12 nvidia-cudnn-cu12")


def legendar(ffmpeg: str, origem: Path, destino_vtt: Path) -> None:
    global _modelo
    if _modelo is None:
        dlls_cuda()
        from faster_whisper import WhisperModel
        _modelo = WhisperModel("large-v3", device="cuda", compute_type="int8_float16")
    segmentos, _ = _modelo.transcribe(
        audio_16k(ffmpeg, origem), language="pt", vad_filter=True, beam_size=5,
        initial_prompt=PROMPT_LEGENDA, condition_on_previous_text=False,
    )
    partes = ["WEBVTT", ""]
    for i, s in enumerate(segmentos, 1):
        texto = s.text.strip()
        if not texto:
            continue
        partes += [str(i), f"{tempo_vtt(s.start)} --> {tempo_vtt(s.end)}", quebrar(texto), ""]
    destino_vtt.write_text("\n".join(partes), encoding="utf-8")


def config_s3() -> dict:
    """Armazenamento S3: Backblaze B2 (VIDEO_S3_*) ou Cloudflare R2 (R2_*)."""
    e = os.environ
    endpoint = e.get("VIDEO_S3_ENDPOINT") or (
        f"https://{e['R2_ACCOUNT_ID']}.r2.cloudflarestorage.com" if e.get("R2_ACCOUNT_ID") else "")
    m = re.search(r"s3\.([a-z0-9-]+)\.backblazeb2\.com", endpoint)
    return {
        "endpoint": endpoint.rstrip("/"),
        "region": e.get("VIDEO_S3_REGION") or (m.group(1) if m else "auto"),
        "key_id": e.get("VIDEO_S3_KEY_ID") or e.get("R2_ACCESS_KEY_ID", ""),
        "secret": e.get("VIDEO_S3_SECRET") or e.get("R2_SECRET_ACCESS_KEY", ""),
        "bucket": e.get("VIDEO_S3_BUCKET") or e.get("R2_BUCKET") or "apexenem-videos",
    }


def cliente_r2():
    import boto3
    c = config_s3()
    return boto3.client(
        "s3",
        endpoint_url=c["endpoint"],
        aws_access_key_id=c["key_id"],
        aws_secret_access_key=c["secret"],
        region_name=c["region"],
    )


def configurar_cors(s3) -> None:
    """O navegador do aluno baixa os pedaços direto do bucket: ele precisa aceitar o site."""
    bucket = config_s3()["bucket"]
    try:
        s3.put_bucket_cors(Bucket=bucket, CORSConfiguration={"CORSRules": [{
            "AllowedOrigins": ["https://www.apexenem.com.br", "https://apexenem.com.br", "http://localhost:3000", "http://localhost:5173"],
            "AllowedMethods": ["GET", "HEAD"], "AllowedHeaders": ["*"], "MaxAgeSeconds": 86400,
        }]})
        print("CORS do bucket configurado.")
    except Exception as e:  # token sem permissão de administrador do bucket
        print(f"AVISO: não consegui configurar o CORS ({e}). Configure no painel do armazenamento (veja README).")


def enviar_r2(s3, pasta: Path, prefixo: str) -> None:
    tipos = {".ts": "video/mp2t", ".m3u8": "application/vnd.apple.mpegurl", ".vtt": "text/vtt"}
    bucket = config_s3()["bucket"]
    for arq in sorted(pasta.iterdir()):
        if arq.suffix not in tipos:
            continue
        s3.upload_file(str(arq), bucket, f"{prefixo}/{arq.name}", ExtraArgs={"ContentType": tipos[arq.suffix]})


def cadastrar(aula: dict, chave_hex: str) -> None:
    import requests
    url = os.environ["SUPABASE_URL"].rstrip("/")
    k = os.environ["SUPABASE_SERVICE_ROLE_KEY"]
    h = {"apikey": k, "Authorization": f"Bearer {k}", "Content-Type": "application/json",
         "Prefer": "resolution=merge-duplicates,return=minimal"}
    r = requests.post(f"{url}/rest/v1/video_lessons?on_conflict=id", headers=h, json=aula, timeout=30)
    r.raise_for_status()
    r = requests.post(f"{url}/rest/v1/video_keys?on_conflict=video_id", headers=h,
                      json={"video_id": aula["id"], "key_hex": chave_hex}, timeout=30)
    r.raise_for_status()


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pasta", required=True, help="pasta com os vídeos (ex.: E:\\ApexEnem)")
    ap.add_argument("--saida", required=True, help="pasta de trabalho para o HLS (precisa de ~15 GB livres)")
    ap.add_argument("--ffmpeg", default=shutil.which("ffmpeg") or "ffmpeg")
    ap.add_argument("--ffprobe", default=shutil.which("ffprobe") or "ffprobe")
    ap.add_argument("--limite", type=int, default=0, help="processa só N vídeos (teste)")
    ap.add_argument("--orcamento-gb", type=float, default=9.0,
                    help="tamanho total de todos os vídeos juntos (padrão 9, para caber nos 10 GB grátis da B2)")
    ap.add_argument("--sem-legendas", action="store_true")
    ap.add_argument("--sem-envio", action="store_true", help="não envia ao R2 nem cadastra (teste local)")
    args = ap.parse_args()

    carregar_env(Path(__file__).with_name(".env"))
    if not args.sem_envio:
        c = config_s3()
        faltando = [n for n, v in (("VIDEO_S3_ENDPOINT", c["endpoint"]), ("VIDEO_S3_KEY_ID", c["key_id"]),
                                   ("VIDEO_S3_SECRET", c["secret"])) if not v]
        faltando += [v for v in ("SUPABASE_URL", "SUPABASE_SERVICE_ROLE_KEY") if not os.environ.get(v)]
        if faltando:
            sys.exit(f"Faltam no scripts/videos/.env: {', '.join(faltando)}")

    raiz, saida = Path(args.pasta), Path(args.saida)
    saida.mkdir(parents=True, exist_ok=True)
    estado_arq = saida / "estado.json"
    estado = json.loads(estado_arq.read_text(encoding="utf-8")) if estado_arq.exists() else {}
    s3 = None if args.sem_envio else cliente_r2()
    if s3:
        configurar_cors(s3)

    videos = sorted(p for p in raiz.rglob("*") if p.suffix.lower() in {".mp4", ".mov", ".mkv"} and not divulgacao(p))
    kbps = kbps_do_orcamento(args.ffprobe, videos, args.orcamento_gb)
    usados: set[str] = {v["id"] for v in estado.values()}
    feitos = 0
    for n, origem in enumerate(videos, 1):
        rel = str(origem.relative_to(raiz))
        if estado.get(rel, {}).get("ok"):
            continue
        if args.limite and feitos >= args.limite:
            break
        pasta_topo = slug(origem.relative_to(raiz).parts[0]) if len(origem.relative_to(raiz).parts) > 1 else "outros"
        area, topico = AREAS.get(pasta_topo, ("Outros", None))
        vid = estado.get(rel, {}).get("id") or slug(f"{pasta_topo}-{titulo_de(origem)}")
        base, i = vid, 2
        while vid in usados and estado.get(rel, {}).get("id") != vid:
            vid, i = f"{base}-{i}", i + 1
        usados.add(vid)
        print(f"[{n}/{len(videos)}] {rel} -> {vid}")

        pasta = saida / vid
        chave = secrets.token_bytes(16)
        converter_hls(args.ffmpeg, args.ffprobe, origem, pasta, chave, kbps)
        tem_legenda = False
        if not args.sem_legendas:
            print("    legendando...")
            legendar(args.ffmpeg, origem, pasta / "pt.vtt")
            tem_legenda = True
        aula = {
            "id": vid, "title": titulo_de(origem), "area": area, "topic": topico or assunto_de(origem),
            "duration_s": int(duracao(args.ffprobe, origem)), "hls_prefix": f"videos/{vid}",
            "has_captions": tem_legenda, "sort": n,
            # "Outros" (não classificados) entram ocultos até alguém revisar.
            "published": area != "Outros", "source_path": rel,
        }
        if not args.sem_envio:
            print("    enviando ao R2...")
            enviar_r2(s3, pasta, aula["hls_prefix"])
            cadastrar(aula, chave.hex())
        estado[rel] = {"id": vid, "ok": not args.sem_envio}
        estado_arq.write_text(json.dumps(estado, ensure_ascii=False, indent=1), encoding="utf-8")
        feitos += 1
    print(f"Pronto: {feitos} vídeo(s) processado(s) nesta rodada.")


if __name__ == "__main__":
    main()
