#!/bin/bash
UA="Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
note() { local t="$1"; shift; local m="$*"; m="${m//%/%25}"; echo "::notice title=$t::${m:0:3500}"; }
flat() { tr '\n\r\t' '   ' | sed 's/  */ /g'; }
N=9789895874125
O=9789896163907
case "$1" in
1)
note dc-novo "$(curl -sL -m 25 "https://urn.porbase.org/isbn/dc/xml?id=$N" | flat)"
note dc-antigo "$(curl -sL -m 25 "https://urn.porbase.org/isbn/dc/xml?id=$O" | flat)"
# colecção ex.: livro numa colecção conhecida (Mil Folhas)
note dc-colecao "$(curl -sL -m 25 "https://urn.porbase.org/isbn/dc/xml?id=9789727595365" | flat)"
note unimarc-novo "$(curl -sL -m 25 "https://urn.porbase.org/isbn/unimarc/txt?id=$N" | sed 's/<[^>]*>//g' | flat)"
note dc-naoexiste "$(curl -sL -m 25 "https://urn.porbase.org/isbn/dc/xml?id=9780000000002" | flat)"
;;
2)
P=$(curl -sL -m 25 -A "$UA" "https://www.wook.pt/pesquisa?keyword=$N")
note wook-meta "$(echo "$P" | grep -oiE '<meta[^>]+(og:|twitter:|itemprop)[^>]*>' | head -30 | flat)"
note wook-ldjson "$(echo "$P" | tr '\n' ' ' | grep -oiE '<script type="application/ld\+json">.{0,3000}' | head -2 | flat)"
note wook-detalhes "$(echo "$P" | flat | grep -oiE '.{0,100}(Editor|Coleção|Colecção|Páginas|Temas|Género).{0,400}' | head -5)"
B=$(curl -sL -m 25 -A "$UA" "https://www.bertrand.pt/pesquisa/$N")
note bertrand-tile "$(echo "$B" | flat | grep -oiE 'id="search-[0-9]+".{0,2500}' | head -1)"
note wook-titulo "$(curl -sL -m 25 -A "$UA" "https://www.wook.pt/pesquisa?keyword=pal%C3%A1cio%20das%20l%C3%A1grimas" | flat | grep -oiE '.{0,300}/livro/.{0,500}' | head -2)"
;;
esac
