# PAINT STRIKE (APK Android)

Jogo de paintball 3D em terceira pessoa. O jogo inteiro é o arquivo
`app/src/main/assets/www/index.html` (com o three.js r160 local em `www/three/`),
aberto num WebView em tela cheia e na horizontal.

## Baixar
Releases → **paint-strike** → `PaintStrike.apk`.

## Gerar uma versão nova
1. Troque `app/src/main/assets/www/index.html` pelo HTML novo do jogo
   (no importmap, aponte `three` para `./three/three.module.js` e `three/addons/` para `./three/addons/`).
2. Aumente `versionCode` e `versionName` em `app/build.gradle`.
3. Faça o push: o GitHub Actions (`.github/workflows/paint-strike-apk.yml`) compila e publica o APK.

A chave `app/paintstrike.keystore` é fixa, então cada APK novo instala por cima do anterior
sem apagar o progresso.

## Diferenças do APK
- Conta, progresso e ajustes ficam salvos no aparelho.
- Salvar na nuvem, ranking online e "nick em uso" só funcionam na versão do Claude.
