# A Minha Biblioteca — app Android

App para gerir a sua biblioteca pessoal. Os livros ficam guardados no telemóvel (base de dados local), e os dados de cada livro são obtidos de duas bases gratuitas: **Google Books** e **Open Library**. Nenhuma delas precisa de conta ou chave.

## Funcionalidades

**Adicionar livros**
- **Câmara**: lê o código de barras (EAN-13/ISBN) na contracapa.
  - *Modo rápido*: guarda cada livro automaticamente e continua a ler, para catalogar uma estante inteira de seguida.
- **ISBN**: escreve-se o ISBN-10 ou ISBN-13, que é validado e convertido.
- **Pesquisar**: pesquisa online por autor, título, tema ou colecção. Escolhe-se o resultado e os dados são completados automaticamente.
- **Manual**: para livros que não existem nas bases online.

Antes de guardar, todos os campos podem ser revistos e editados: título, autores, colecção, temas, editora, ano, páginas, localização na estante, notas e "já li". A app avisa se o livro já estiver na biblioteca.

**Pesquisar na biblioteca**
- Pesquisa por tudo, autor, título, tema ou colecção. Ignora maiúsculas e acentos, por isso "saramago" encontra "José Saramago".
- Ordena por mais recentes, título, autor ou colecção.
- No ecrã de um livro, toque num autor, num tema ou na colecção para ver todos os livros relacionados.

**Explorar**
- Listas de autores, temas e colecções, com o número de livros de cada.
- Estatísticas: total de livros, lidos e autores.

**Cópia de segurança**
- Menu ⋮ → Exportar/Importar um ficheiro JSON (para o Google Drive, por exemplo).

## Como obter o APK

### Opção A — Sem computador, pelo GitHub (funciona a partir do telemóvel)
1. Crie uma conta gratuita em github.com e um repositório novo.
2. Carregue todos os ficheiros desta pasta (botão "Add file → Upload files").
3. Vá ao separador **Actions**: o workflow "Compilar APK" corre sozinho e demora cerca de 5–8 min.
4. Abra a execução concluída e descarregue o artefacto **MinhaBiblioteca-apk** (é um .zip que contém o `app-debug.apk`).
5. No telemóvel, abra o APK e autorize a "instalação de fontes desconhecidas".

### Opção B — Android Studio
1. Abra esta pasta no Android Studio (versão Ladybug ou mais recente).
2. Espere pela sincronização do Gradle e carregue em ▶ com o telemóvel ligado por USB (depuração USB ativa).

## Notas técnicas
- Kotlin + Jetpack Compose (Material 3), Room, CameraX + ML Kit (leitura de códigos de barras, funciona offline), Coil para as capas.
- Requer Android 8.0 ou superior.
- A Google Books funciona sem chave. Se usar muito a app e atingir o limite, crie uma chave gratuita na Google Cloud e coloque-a em `GOOGLE_API_KEY`, no ficheiro `net/BookApi.kt`.
- Edições portuguesas mais antigas ou pouco comuns podem não ter dados online. Nesses casos, preenche-os à mão.
