# Ligar o Firebase (push e login com Google/Apple)

O código já está no app e no servidor. Sem os passos abaixo, tudo fica **desligado** (os botões de login social nem aparecem) e o resto do app funciona normal.

## 1. Projeto no Firebase
1. Em https://console.firebase.google.com crie um projeto.
2. Adicione um app **Android** (pacote `app.vaniala.achievements`) e um app **iOS** (bundle `app.vaniala.achievements`).
3. Baixe `google-services.json` e coloque em `android/app/`. Baixe `GoogleService-Info.plist` e arraste para `ios/iosApp/` no Xcode (marque o alvo Conquistas). Os dois estão no `.gitignore`.

## 2. Servidor (Render)
1. Firebase > Configurações do projeto > Contas de serviço > Gerar nova chave privada.
2. No Render, crie `FIREBASE_SERVICE_ACCOUNT` com o conteúdo do JSON (ou em base64: `base64 -i chave.json | pbcopy`). Faça um deploy.

## 3. Login com Google
- Firebase > Authentication > Método de login > ative **Google**.
- Android: em Configurações do projeto, cadastre a impressão digital **SHA-1** do app (`./gradlew signingReport`) e baixe o `google-services.json` de novo.
- iOS: o esquema de URL do Google (`REVERSED_CLIENT_ID`) já está no `ios/Info.plist`. Se um dia trocar de projeto Firebase, atualize esse valor com o do novo `GoogleService-Info.plist`.

## 3b. Login com Facebook
- Em https://developers.facebook.com crie um app (tipo "Consumidor") e ative **Facebook Login**.
- Firebase > Authentication > ative **Facebook** e cole o ID e a chave secreta do app do Facebook.
- Copie o endereço de redirecionamento que o Firebase mostra (termina em `/__/auth/handler`) para o Facebook Login > URIs de redirecionamento OAuth válidos.
- Android e iOS usam o navegador do Firebase: não precisa instalar o SDK do Facebook.
- O app do Facebook começa em modo de desenvolvimento (só você e testadores entram); para o público, publique o app lá.

## 4. Login com Apple (iOS)
- Conta de desenvolvedor Apple (paga). No Xcode, Signing & Capabilities > **Sign in with Apple**.
- Firebase > Authentication > ative **Apple**.

## 5. Push no iOS
- Xcode > Signing & Capabilities > **Push Notifications** (e Background Modes > Remote notifications).
- Apple Developer > Chaves > crie uma chave **APNs**, e envie em Firebase > Configurações > Cloud Messaging.
- Só funciona em aparelho de verdade, não no simulador.

## Estado atual (projeto `conquistas-1d063`)
- Feito: projeto, app Android e app iOS cadastrados, SHA-1 de debug, login com **Google** ligado, `FIREBASE_SERVICE_ACCOUNT` no Render (o servidor responde 401, e não 503, a um token falso de `/auth/social`).
- Falta: SHA-1 de **release** (vem do Play Console), Facebook (app no developers.facebook.com), Apple (conta paga) e push no iOS (chave APNs). Os arquivos `google-services.json` e `GoogleService-Info.plist` ficam fora do Git: guarde uma cópia segura e, para builds de loja, use os Secrets do GitHub.

## Como o app se comporta
- O push só é registrado se a pessoa ligou **Avisos no celular**. Ao sair da conta ou desligar, o aparelho é removido do servidor.
- Quem entra com Google/Apple recebe uma conta nova. Se o e-mail já tem conta com senha, o servidor recusa e pede a senha (para ninguém tomar uma conta que não é dele).
