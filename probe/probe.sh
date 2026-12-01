#!/bin/bash
note() { echo "::notice title=$1::$2"; }
W="https://img.wook.pt/images/o-palacio-das-lagrimas-jose-rodrigues-dos-santos/MXwzMzkxNTEyMHwzMzQ5MTE2OXwxNzkwODQ1NDQ1MDAwfHwzNjQyOA==/500x"
for ua in "okhttp/4.12.0" "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile"; do
  note "wook-img [$ua]" "$(curl -s -o /dev/null -m 20 -A "$ua" -w '%{http_code} %{content_type} %{size_download}' "$W")"
done
note "wook-img sem UA" "$(curl -s -o /dev/null -m 20 -H 'User-Agent:' -w '%{http_code} %{content_type} %{size_download}' "$W")"
B=$(curl -sL -m 20 -A "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile" "https://www.bertrand.pt/pesquisa/9789895874125" | grep -oE 'https://img\.bertrand\.pt/[^"]+' | head -1)
note "bertrand-img-url" "$B"
note "bertrand-img okhttp" "$(curl -s -o /dev/null -m 20 -A okhttp/4.12.0 -w '%{http_code} %{content_type} %{size_download}' "${B//&amp;/&}")"
note "openlib-cover-isbn" "$(curl -sL -o /dev/null -m 20 -w '%{http_code} %{content_type} %{size_download}' "https://covers.openlibrary.org/b/isbn/9789895874125-L.jpg?default=false")"
note "openlib-cover-antigo" "$(curl -sL -o /dev/null -m 20 -w '%{http_code} %{content_type} %{size_download}' "https://covers.openlibrary.org/b/isbn/9789896163907-L.jpg?default=false")"
P=$(curl -sL -m 20 -A "Mozilla/5.0 (Linux; Android 14) Chrome/124 Mobile" "https://www.wook.pt/pesquisa?keyword=9789896163907")
note "wook-antigo-og" "$(echo "$P" | grep -oE '<meta property="og:image" content="[^"]+"' | head -1)"
