# HANDOFF — Vynex Editor, fase 1

Pedido: editor de vídeo Android completo (timeline, mídia, efeitos, texto, áudio, exportação), arquitetura modular, base funcional.

## Fatos medidos
- `core/` compilado com Kotlin 2.0.21 (sem o plugin de serialização, indisponível offline) e 10 checagens da timeline
  passaram (inserir, dividir com velocidade, apagar com ripple, duplicar/mover, faixas livres, aparar, tamanho de exportação).
- APIs do Media3 conferidas no código-fonte do branch `release`: `EditedMediaItemSequence.Builder(Set)` + `addItems/addGap`,
  `Composition.Builder(List).setEffects`, `EditedMediaItem.Builder.setSpeed(SpeedProvider)/setDurationUs/setFrameRate`,
  `CompositionPlayer.setComposition(composition, startPositionMs)` e a exigência de `durationUs` em todo item.

## Suposições (ver README, "Pontos a verificar")
- Timestamps por item são cumulativos na sequência (`EffectTime`).
- `CompositionPlayer` aplica efeitos de nível Composition (overlays de texto/sticker).

## Não feito
- `:app` nunca foi compilado (sem Android SDK e sem acesso ao Maven nesta máquina).
- Nada foi executado em aparelho.

## Próximo passo verificável
`./gradlew :core:test :app:assembleDebug` → corrigir erros de compilação → instalar → importar 2 vídeos, aplicar
fade no 2º, olhar `adb logcat -s VynexTime` e confirmar a base de tempo → exportar 1080p/30 e conferir na galeria.
