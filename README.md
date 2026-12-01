# ParaFatec Terminal (Totem de Pátio)

Aplicativo Android em Java criado para rodar em modo kiosk em tablets antigos (Android 4.0.3 / API 15), permitindo ao cliente realizar check-in e check-out lendo seu QR Code diretamente no totem.

## Desafios técnicos abordados

- Comunicação HTTPS com TLS 1.2 em dispositivos API 15 usando OkHttp 3.12.x e `SSLSocketFactory` customizado.
- Leitura contínua de QR Code com câmera legada (`Camera.PreviewCallback` + ZXing).
- Feedback por voz (`TextToSpeech`) e atualização remota via manifesto JSON.

## Nota sobre esta versão

Versão pública sanitizada para portfólio. Chaves de API e segredos de demo foram substituídos por placeholders (`YOUR_API_KEY`, `DEMO_ONLY_16BYTE`).
