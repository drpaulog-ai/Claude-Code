#!/bin/bash
# Testa fontes de dados de livros e emite anotações com o resultado
probe() {
  local name="$1" url="$2"
  local raw code body final
  raw=$(curl -sL -m 25 -A "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36" -w '\n%{http_code} %{url_effective}' "$url")
  code=$(echo "$raw" | tail -1)
  body=$(echo "$raw" | sed '$d' | tr '\n\r\t' '   ' | sed 's/  */ /g')
  local hit="nao"
  echo "$body" | grep -qiE "l.grimas|lagrimas|anjo branco" && hit="SIM"
  local snip
  snip=$(echo "$body" | grep -oiE '.{0,250}(l.grimas|lagrimas|anjo branco).{0,350}' | head -1)
  [ -z "$snip" ] && snip="${body:0:500}"
  snip="${snip//%/%25}"
  echo "::notice title=$name|$hit|$code::${snip}"
}
N=9789895874125
O=9789896163907
case "$1" in
1)
probe "google-isbn-novo" "https://www.googleapis.com/books/v1/volumes?q=isbn:$N"
probe "google-isbn-antigo" "https://www.googleapis.com/books/v1/volumes?q=isbn:$O"
probe "openlib-novo" "https://openlibrary.org/api/books?bibkeys=ISBN:$N&format=json&jscmd=data"
probe "porbase-dc-xml-novo" "http://urn.porbase.org/isbn/dc/xml?id=$N"
probe "porbase-dc-xml-antigo" "http://urn.porbase.org/isbn/dc/xml?id=$O"
probe "porbase-json-antigo" "http://urn.porbase.org/isbn/json?id=$O"
probe "porbase-unimarc-antigo" "https://urn.porbase.org/isbn/unimarc/txt?id=$O"
probe "porbase-unimarc-novo" "https://urn.porbase.org/isbn/unimarc/txt?id=$N"
;;
2)
probe "bertrand-novo" "https://www.bertrand.pt/pesquisa/$N"
probe "wook-novo" "https://www.wook.pt/pesquisa?keyword=$N"
probe "fnac-novo" "https://www.fnac.pt/SearchResult/ResultList.aspx?Search=$N"
probe "google-texto-novo" "https://www.googleapis.com/books/v1/volumes?q=pal%C3%A1cio+das+l%C3%A1grimas+rodrigues+dos+santos"
probe "openlib-search" "https://openlibrary.org/search.json?q=palacio+das+lagrimas+rodrigues&fields=title,isbn&limit=3"
probe "continente-novo" "https://www.continente.pt/pesquisa/?q=$N"
probe "porbase-sru-antigo" "https://urn.porbase.org/isbn/sru?query=$O"
probe "porbase-dc-json-antigo" "https://urn.porbase.org/isbn/dc/json?id=$O"
;;
esac
