# ApexEnem Android — Mockup v0.1

App Android nativo em **Jetpack Compose + Material 3**, replicando a identidade
visual da web (gradiente azul→roxo, tipografia extra-bold, tema claro + escuro).

## O que esta versão entrega

Apenas **mockup visual** com dados estáticos — zero backend, zero rede.
O objetivo é alinhar a UX antes de plugar Supabase, Resend e a API Express.

6 telas:

| Rota | Tela | Propósito |
|---|---|---|
| Entrada | **Login** | hero + email/senha + "Criar conta grátis" + microcopy "Sem cartão" |
| `dashboard` | **Início** | hero com streak, moedas, 3 stats, 4 atalhos de ação, card da sala semanal |
| `redacao` | **Redação** | tema + texto + "Enviar foto"; ao tocar "Corrigir" aparece nota 760 + 5 competências |
| `simulado` | **Simulado** | 4 áreas do ENEM + simulado completo, cronômetro e TRI no copy |
| `aulas` | **Aulas** | 5 aulas sugeridas com ícone por área, custo em moedas |
| `perfil` | **Perfil** | avatar, nível, seções LGPD/plano/suporte, botão Sair |

Navegação: `NavigationBar` (5 tabs) após o Login.

## Como abrir

Pré-requisitos: **Android Studio Ladybug+** (ou Hedgehog com o plugin Compose 2.1 atualizado), **JDK 17**, **Android SDK 35**.

1. No Android Studio: **File → Open** → selecione a pasta `android/` deste repositório.
2. Aguarde o Gradle sincronizar (baixa Compose BOM, Material 3, Navigation Compose).
3. Rode no emulador ou celular físico (`Run → app`).
4. Tela de login aceita qualquer coisa; toque em **Entrar** para navegar.

Sem Android Studio, dentro da pasta `android/`:

```bash
./gradlew assembleDebug
./gradlew installDebug
```

(Precisa do `gradle-wrapper.jar` — o Android Studio gera na primeira sync; ou gere com `gradle wrapper --gradle-version 8.11`.)

## Estrutura

```
android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml      ← todas as versões num só lugar
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/values/{strings.xml, themes.xml}
        └── java/com/apexenem/android/
            ├── MainActivity.kt
            ├── ui/theme/Theme.kt
            ├── ui/nav/AppNav.kt
            └── ui/screens/
                ├── LoginScreen.kt
                ├── DashboardScreen.kt
                ├── RedacaoScreen.kt
                ├── SimuladoScreen.kt
                ├── AulasScreen.kt
                └── PerfilScreen.kt
```

## Próximo passo (após aprovação)

1. **Autenticação real** com `supabase-kt` + Credential Manager (sign in com e-mail/senha e com Google).
2. **Supabase client** — `profiles`, `essay_corrections`, `simulado_history`, `wallets`, `salas`.
3. **API ApexEnem** — `/api/correct`, `/api/lesson`, `/api/salas/track`, `/api/user-data-export`, `/api/retention` (guard).
4. **2FA TOTP** com `androidx.biometric` + recuperação por e-mail.
5. **Camera** para enviar redação manuscrita (CameraX).
6. **Offline-first** com Room para redações em rascunho.
7. **Push** (FCM) para lembrete de streak e resultado de correção.
8. **Edge-to-edge + adaptive layout** (tablets, foldables, Chromebook).
9. **AdSense mobile SDK** para o rewarded ad de +5 moedas.
10. **Google Play policy**: declarar coleta de dados pessoais de menores (ECA Digital).
