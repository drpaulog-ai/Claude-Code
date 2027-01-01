# MangaStudio

App Android que transforma uma história em banda desenhada a cores, para ler a deslizar, como um webtoon.

- `app/src/main/assets/engine.js`: guião (Gemini), desenhos (FLUX.2 klein na Cloudflare Workers AI), montagem da tira, PDF e ZIP
- `app/src/main/assets/index.html` e `app.js`: ecrãs
- `app/src/main/java/.../MainActivity.java`: rede, escolha de imagens e gravação de ficheiros

As chaves são introduzidas na app e ficam só no telemóvel. Não há chaves de serviços, histórias nem imagens pessoais neste código.
Tipos de letra: Comic Neue e Bangers (licença OFL, em `assets`).
