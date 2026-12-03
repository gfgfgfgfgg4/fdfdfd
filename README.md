# Vynex Editor

Editor de vídeo para Android (Kotlin + Jetpack Compose + Media3 Transformer), focado em TikTok, Shorts, Reels e vídeos comuns.

## Build

Requisitos: Android Studio recente (com JDK 17+), Android SDK 36.

```bash
./gradlew :core:test            # testes do motor de timeline (JVM puro)
./gradlew :app:assembleDebug    # APK em app/build/outputs/apk/debug/
./gradlew :app:installDebug     # instala no aparelho conectado
```

Versões (gradle/libs.versions.toml): AGP 9.2.1 (Gradle 9.4.1), Kotlin 2.3.20, Compose BOM 2026.09.00,
Media3 1.11.1, kotlinx.serialization 1.11.0, activity 1.13.0, lifecycle 2.11.0, core-ktx 1.18.0. minSdk 29, target 36.

## Módulos e pacotes

```
core/   (Kotlin/JVM puro, testável sem Android)
  model/        Project, Track, Clip (MediaClip, AudioClip, TextClip, StickerClip), estilos, transform
  timeline/     TimelineEngine: inserir, dividir, apagar, duplicar, mover, aparar, velocidade, snap
  history/      EditHistory (undo/redo de snapshots imutáveis)
  effects/      catálogo de efeitos e filtros (ids estáveis salvos no projeto)
  export/       ExportSettings + ExportMath (tamanho de saída, bitrate, estimativa)
  ai/           contratos para IA futura (legendas, remoção de fundo, tracking, auto-enhance, beats)

app/
  project/      ProjectRepository (JSON atômico em filesDir/projects/<id>)
  media/        MediaImporter (photo picker/SAF, permissão persistente ou cópia), ThumbnailCache
  engine/       CompositionFactory (Project -> Media3 Composition), OverlayFactory, TextRenderer
  engine/effects ClipTransformEffect (matriz), ClipColorEffect (RgbMatrix), ShaderEffect (GLSL), EffectTime
  audio/        GainAudioProcessor (volume + fades), VoiceRecorder (narração)
  render/       PreviewController (CompositionPlayer)
  export/       ExportController (Transformer), GallerySaver (MediaStore), DeviceCapabilities (4K)
  ui/           home, editor (tela, timeline, painéis), export, componentes, tema
```

## Pontos a verificar no aparelho (ainda não medidos)

1. **Base de tempo dos efeitos por clipe** — `EffectTime.ITEM_TIMESTAMPS_CUMULATIVE`. Em build debug, o logcat
   (`adb logcat -s VynexTime`) mostra `clipStart` e `pts` de cada clipe. Se o `pts` do 2º clipe recomeçar perto de 0,
   mude a constante para `false`. Afeta fades, transições, shake/zoom/flash e efeitos com tempo.
2. **Overlays (texto/sticker) no preview** — são aplicados como efeito de nível de Composition. Na exportação
   (Transformer) isso é suportado; no `CompositionPlayer` não confirmei. Se o texto aparece no vídeo exportado mas
   não no preview, essa é a causa.
3. **`BaseAudioProcessor.onFlush()`** — se o Media3 1.11 mudou a assinatura, o compilador vai apontar em
   `GainAudioProcessor`; ajuste o override.

## Ainda não implementado

- Reverse (precisa de um passe de pré-renderização decodificando de trás pra frente; botão desativado).
- Crossfade real entre clipes (o Media3 ainda não suporta crossfade em Composition; há dip preto/branco, flash e zoom).
- Vídeo sobreposto (picture-in-picture); imagens sobrepostas funcionam.
- Forma de onda nos clipes de áudio; keyframes; efeitos com início/fim próprios na timeline (hoje valem para o clipe todo).

## Novidades da 1.1

- Tela de **Presets** (Shakes, Transições, Efeitos, CCs, Textos), com busca, destaque do dia, favoritos ("Salvos")
  e "Seus presets" (salva o look do clipe). Tocar num preset aplica ao vivo no clipe ("ver rodando");
  "Aplicar" confirma (1 passo de desfazer), "Voltar" desfaz.
- Efeitos novos: zoom blur, glow, impacto, shake lateral, shake vertical, balanço.
- Editor reorganizado: barra inferior (Editar, Áudio, Texto, Efeitos, Presets, Camada, Filtros, Ajustar, Stickers,
  Formato), botão de silenciar a faixa principal, faixas "+ Adicionar áudio/texto", tela cheia, desfazer/refazer
  ao lado do play.
