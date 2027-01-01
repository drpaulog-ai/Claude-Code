"use strict";
const $ = i => document.getElementById(i), E = $("ecra");
function el(t, a, ...f) { const e = document.createElement(t); for (const [k, v] of Object.entries(a || {})) k.startsWith("on") ? e.addEventListener(k.slice(2), v) : k in e ? e[k] = v : e.setAttribute(k, v); e.append(...f.flat().filter(x => x != null && x !== false)); return e; }
const bt = (x, f, c = "") => el("button", { textContent: x, className: c, onclick: f });
let L = null, vista = "inicio", aba = "ler", TR = null, urls = [], gravador;
const EXEMPLO = "Numa aldeia piscatória, a Inês, uma rapariga de 12 anos com um casaco amarelo, encontra na praia uma lanterna antiga que só acende quando alguém diz a verdade. O avô Tomás, um velho faroleiro de barba branca, reconhece-a: desapareceu na noite em que o farol se apagou e um barco se perdeu. Ele sempre disse que foi a tempestade. Nessa noite o nevoeiro volta e o farol avaria. Para a lanterna acender e guiar os barcos, o avô tem de contar o que aconteceu: adormeceu. A luz rompe o nevoeiro, os pescadores chegam a salvo, e a Inês senta-se ao lado dele para o ajudar a vigiar.";
const aviso = m => { $("aviso").hidden = !m; $("aviso").firstChild.textContent = m || ""; if (m) $("aviso").scrollIntoView({ block: "center" }); };
$("aviso").lastChild.onclick = () => aviso("");
const falha = e => { aviso(e.message || String(e)); if (e.tipo === "config" && vista !== "def") origem = vista; if (e.tipo === "config") ir("def"); if (e.tipo === "config") aviso(e.message); };
const tenta = (f, ocupado) => async e => { const b = e && e.currentTarget, x = b && b.textContent; aviso(""); if (b) { b.disabled = true; if (ocupado) b.textContent = ocupado; } try { await f(b); } catch (q) { falha(q); } finally { if (b) { b.disabled = false; if (ocupado) b.textContent = x; } } };
const mudou = () => { clearTimeout(gravador); gravador = setTimeout(() => gravar().catch(falha), 500); };
const gravar = async () => { clearTimeout(gravador); if (L) await Dados.guardar(L); };
async function foto(k, e) { const b = await Dados.imagem(k); if (!b) return false; const u = URL.createObjectURL(b); urls.push(u); e.src = u; return true; }
const campo = (r, o, k, a = {}) => el("label", {}, r, el(a.rows ? "textarea" : "input", { value: o[k], maxLength: 600, ...a, oninput(e) { o[k] = e.target.value; mudou(); a.depois && a.depois(); } }));
const opc = (r, o, k, os, d) => el("label", {}, r, el("select", { onchange(e) { o[k] = e.target.value; mudou(); d && d(); } }, os.map(([v, x]) => el("option", { value: v, textContent: x, selected: o[k] === v }))));

// ---------- navegação ----------
async function ir(v, a) {
  await gravar(); vista = v; if (a) aba = a; urls.splice(0).forEach(URL.revokeObjectURL); if (obs) obs.disconnect();
  document.body.classList.remove("limpo"); if (v === "inicio") L = null; if (v === "livro") await ligar(L);
  $("voltar").hidden = v === "inicio"; $("def").hidden = v === "def"; $("sep").hidden = v !== "livro"; $("tit").textContent = v === "livro" ? L.titulo : v === "def" ? "Definições" : v === "novo" ? "Novo livro" : v === "elenco" ? "Elenco fixo" : "MangaStudio";
  E.className = v === "livro" && aba === "ler" ? "ler" : ""; E.style.background = "";
  await ({ inicio, novo, def: definicoes, livro, elenco })[v](); scrollTo(0, 0); barra();
}
let origem = "inicio";
$("voltar").onclick = () => onBack();
$("def").onclick = () => { origem = vista; ir("def").catch(falha); };
window.onBack = () => { if (vista === "inicio") return false; if (vista === "elenco") { sairElenco().catch(falha); return true; } if (vista === "def" && origem !== "def" && (origem !== "livro" || L)) ir(origem).catch(falha); else ir("inicio").catch(falha); return true; };

// ---------- início ----------
async function inicio() {
  const ls = await Dados.livros(), imp = el("input", { type: "file", accept: "*/*", hidden: true, onchange: tenta(async () => { const f = imp.files[0]; imp.value = ""; if (!f) return; const r = await importar(f); if (r.elenco) { await abrirElenco(); return aviso(`${r.n === 1 ? "Entrou 1 personagem" : `Entraram ${r.n} personagens`} no elenco.${r.saltadas ? ` ${r.saltadas} já lá estavam e ficaram como estão.` : ""}`); } L = r; await ir("livro", "ler"); }) });
  E.replaceChildren(el("div", { className: "g" },
    !ls.length && el("div", {}, el("h2", { textContent: "Da ideia à banda desenhada" }), el("p", { textContent: "Escreva uma história. A app faz o guião, desenha as vinhetas a cores e monta tudo para ler a deslizar, como um webtoon." })),
    bt("Criar um livro", () => ir("novo").catch(falha), "p cheio"), bt("Elenco fixo", () => abrirElenco().catch(falha), "cheio"), bt("Abrir um ficheiro guardado", () => imp.click(), "cheio"), imp,
    ls.map(l => { const i = el("img", { alt: "" }); foto(l.capa.id, i).then(ok => ok || i.replaceWith(el("i"))); return el("button", { className: "livro", onclick: () => { L = l; ir("livro", "ler").catch(falha); } }, i, el("span", {}, el("b", { textContent: l.titulo }), el("span", { className: "nota", textContent: `${l.cenas.length} vinhetas, ${ESTILOS[l.estilo][0].toLowerCase()}` }))); })));
}
// ---------- elenco fixo ----------
let deLivro = null;
async function abrirElenco() {
  await gravar(); deLivro = vista === "livro" ? L : null;
  L = { soElenco: true, id: "elenco", estilo: ESTILOS[Native.get("estilo_elenco")] ? Native.get("estilo_elenco") : "comic", personagens: await Dados.elenco() }; await ir("elenco");
}
async function sairElenco() { await gravar(); L = deLivro; deLivro = null; await (L ? ir("livro", "pers") : ir("inicio")); }
function elenco() {
  E.replaceChildren(el("div", { className: "g" }, el("p", { style: "margin:0", textContent: "Estas personagens servem para todos os livros. Faça o retrato de cada uma só uma vez: os episódios seguem-no todos." }),
    el("p", { className: "nota", style: "margin:0", textContent: "Em “Papel na história”, escreva também as alcunhas e o cargo, para o guião a reconhecer." }),
    opc("Estilo dos retratos", L, "estilo", Object.entries(ESTILOS).map(([k, v]) => [k, v[0]]), () => Native.set("estilo_elenco", L.estilo)), L.personagens.map(cartaoPers),
    bt("Nova personagem", tenta(async () => { const p = { id: novoId(), nome: "Nova personagem", papel: "", visual: "", ordem: Date.now(), elenco: true }; L.personagens.push(p); await gravar(); elenco(); E.querySelector(`[data-p="${p.id}"]`).scrollIntoView(); }), "cheio"),
    L.personagens.length && bt("Guardar cópia do elenco", tenta(async () => { await gravar(); await entregar(await copiaElenco(), "Elenco.mangastudio.json", "application/json", false); aviso("Guardado na pasta Transferências/MangaStudio."); }, "A guardar…"), "cheio")));
}

const R = { fora: new Set(), argumento: "", n: "20", autor: "", estilo: "manhwa" };
async function novo() {
  const fixas = await Dados.elenco(); if (fixas.length && !R.visto) { R.visto = true; R.estilo = Native.get("estilo_elenco") || "comic"; } // o mesmo estilo dos retratos
  const arg = el("textarea", { rows: 9, value: R.argumento, oninput(e) { R.argumento = e.target.value; } });
  const sel = (r, k, os) => el("label", {}, r, el("select", { onchange(e) { R[k] = e.target.value; } }, os.map(([v, x]) => el("option", { value: v, textContent: x, selected: R[k] === v }))));
  E.replaceChildren(el("h2", { textContent: "Que história quer contar?" }), el("p", { className: "nota", textContent: "Serve uma ideia, um resumo ou o argumento completo. Se já sabe como são as personagens, descreva-as aqui. Pode juntar imagens delas a seguir." }),
    el("label", {}, "História", arg), el("p", {}, bt("Usar uma história de exemplo", () => { arg.value = R.argumento = EXEMPLO; })),
    el("div", { className: "dois" }, sel("Tamanho", "n", [["12", "Curto, 12 vinhetas"], ["20", "Médio, 20"], ["35", "Longo, 35"], ["55", "Muito longo, 55"]]), sel("Estilo", "estilo", Object.entries(ESTILOS).map(([k, v]) => [k, v[0]]))),
    el("label", { style: "margin-top:14px" }, "Autor", el("input", { value: R.autor, maxLength: 60, oninput(e) { R.autor = e.target.value; } })),
    fixas.length ? el("div", { className: "cx", style: "margin-bottom:14px" }, el("h3", { textContent: "Elenco fixo a usar" }), el("p", { className: "nota", style: "margin:0", textContent: "Entram no guião só as que a história referir." }), el("div", {}, fixas.map(p => el("label", { className: "esc" }, el("input", { type: "checkbox", checked: !R.fora.has(p.id), onchange(e) { R.fora[e.target.checked ? "delete" : "add"](p.id); } }), p.nome)))) : "",
    bt("Criar guião", tenta(async () => {
      if (R.argumento.trim().length < 15) throw new Erro("Escreva pelo menos uma frase com a ideia da história.");
      Native.working(true); try { L = await criarGuiao(R.argumento.trim(), +R.n, { autor: R.autor, estilo: R.estilo }, fixas.filter(p => !R.fora.has(p.id))); } finally { Native.working(!!TR); }
      await Dados.guardar(L); R.argumento = ""; await ir("livro", "pers");
    }, "A escrever o guião, 1 a 3 minutos…"), "p cheio"));
}

// ---------- definições ----------
function definicoes() {
  const c = {}, inp = (k, r, seg) => el("label", {}, r, c[k] = el("input", { type: seg ? "password" : "text", autocomplete: "off", autocapitalize: "off", spellcheck: false, value: seg ? "" : Native.get(k), placeholder: seg && Native.get(k) ? "Guardada. Escreva só para a mudar." : "" }));
  E.replaceChildren(el("div", { className: "g" },
    el("div", { className: "cx" }, el("h2", { textContent: "1. Gemini, para o guião" }), el("ol", { style: "margin:0" }, el("li", { textContent: "Abra a página das chaves e entre com a sua conta Google." }), el("li", { textContent: "Crie uma chave, copie-a e cole-a aqui." })),
      bt("Abrir a página do Gemini", () => Native.open("https://aistudio.google.com/apikey")), inp("gemini", "Chave do Gemini", true)),
    el("div", { className: "cx" }, el("h2", { textContent: "2. Cloudflare, para os desenhos" }), el("ol", { style: "margin:0" }, el("li", { textContent: "Crie uma conta gratuita. Não precisa de cartão nem de domínio." }), el("li", { textContent: "Na página Workers AI, escolha “Use REST API”." }), el("li", { textContent: "Carregue em “Create a Workers AI API Token”, confirme e copie a chave." }), el("li", { textContent: "Copie também o “Account ID” da mesma página." })),
      bt("Abrir a página da Cloudflare", () => Native.open("https://dash.cloudflare.com/?to=/:account/ai/workers-ai")), inp("cf_conta", "Account ID"), inp("cf_chave", "Chave da Cloudflare", true)),
    bt("Guardar e testar", tenta(async () => {
      const v = k => c[k].value.trim();
      if (v("gemini")) Native.set("gemini", v("gemini"));
      const conta = v("cf_conta"), chave = v("cf_chave") || Native.get("cf_chave");
      if (conta || v("cf_chave")) { if (!/^[a-f0-9]{32}$/i.test(conta)) throw new Erro("O Account ID tem 32 letras e números. Confirme se o copiou inteiro."); await testarCloudflare(conta, chave); Native.set("cf_conta", conta); Native.set("cf_chave", chave); }
      const falta = [!Native.get("gemini") && "Gemini", !Native.get("cf_chave") && "Cloudflare"].filter(Boolean);
      await ir("def"); aviso(falta.length ? "Guardado. Ainda falta: " + falta.join(" e ") + "." : "Está tudo pronto. Já pode criar livros.");
    }, "A testar…"), "p cheio"),
    el("p", { className: "nota", textContent: "As chaves ficam só neste telemóvel. O texto, e também as imagens quando a app compara as personagens ou lê o aspeto delas, vão para a Google, que no plano gratuito os pode usar para melhorar os produtos dela. Os pedidos de desenho e as imagens das personagens vão para a Cloudflare." }),
    el("p", { className: "nota", textContent: `Hoje já gastou ${Math.round(Math.min(100, gasto() / LIMITE * 100))}% dos desenhos grátis. O contador recomeça à meia-noite, hora UTC.` })));
}

// ---------- livro ----------
let obs = null;
async function livro() {
  $("sep").replaceChildren(...[["ler", "Ler"], ["vin", "Vinhetas"], ["pers", "Personagens"], ["mais", "Livro"]].map(([k, x]) => el("button", { role: "tab", textContent: x, "aria-selected": String(aba === k), onclick: () => ir("livro", k).catch(falha) })));
  await ({ ler, vin: vinhetas, pers: personagens, mais })[aba]();
}
async function ler() {
  E.style.background = L.fundo === "branco" ? "#fff" : "#101012"; const l = L;
  const alt = i => { const c = i < 0 ? l.capa : l.cenas[i], [w, h] = FORMATOS[c.formato]; return w + "/" + (h + (c.falas.length ? 260 : 80)); };
  obs = new IntersectionObserver(es => { for (const e of es) if (e.isIntersecting) { obs.unobserve(e.target); pintar(e.target); } }, { rootMargin: "1800px 0px" });
  E.replaceChildren(...[-1, ...l.cenas.keys()].map(i => { const c = i < 0 ? l.capa : l.cenas[i]; return el("img", { className: "tira", "data-i": i, "data-esp": "", style: "aspect-ratio:" + alt(i), alt: i < 0 ? "Capa: " + l.titulo : [c.descricao, ...c.falas.map(f => (f.quem ? f.quem + ": " : "") + f.texto)].join(". ") }); }));
  E.querySelectorAll(".tira").forEach(e => obs.observe(e));
}
async function pintar(e) {
  try { const b = await bloco(L, +e.dataset.i); if (!e.isConnected) return; const u = URL.createObjectURL(b.blob); urls.push(u); e.src = u; e.style.aspectRatio = b.w + "/" + b.h; e.removeAttribute("data-esp"); } catch (x) { if (e.isConnected) falha(x); }
}
function falasDe(c, cx) {
  const de = () => cx.replaceChildren(...c.falas.map((f, i) => el("div", { className: "fala" }, campo("Texto do balão", f, "texto", { rows: 2, maxLength: 220 }),
    el("div", { className: "dois" }, opc("Quem", f, "quem", [["", "Ninguém"], ...L.personagens.map(p => [p.nome, p.nome])]), opc("Tipo", f, "tipo", [["fala", "Fala"], ["pensamento", "Pensamento"], ["grito", "Grito"], ["narracao", "Narração"]])),
    el("div", { className: "dois" }, opc("Lugar", f, "lugar", [["auto", "Automático"], ["cima", "Em cima"], ["baixo", "Em baixo"]]), el("label", {}, " ", bt("Apagar balão", () => { c.falas.splice(i, 1); mudou(); de(); }, "cheio"))))), ...(c.falas.length < 5 ? [bt("Juntar balão", () => { c.falas.push({ quem: "", texto: "", tipo: "fala", lugar: "auto" }); mudou(); de(); })] : []));
  de();
}
function cartao(c, i) {
  const im = el("img", { className: "fig", alt: c.descricao, style: `aspect-ratio:${FORMATOS[c.formato].join("/")}` }), falas = el("div", { className: "g" }), ac = el("div", { className: "ac" }), cena = el("textarea", { rows: 5, maxLength: 1400, value: c.cena, oninput(e) { c.cena = e.target.value; mudou(); } });
  const cx = el("div", { className: "cx", "data-cena": c.id }, ...[el("h3", { textContent: i < 0 ? "Capa" : "Vinheta " + (i + 1) }), c.alerta && el("p", { style: "margin:0;border-left:4px solid var(--acento);padding-left:10px", textContent: "A rever: " + c.alerta }), im, ac].filter(Boolean));
  foto(c.id, im).then(async tem => {
    if (!tem) im.hidden = true; const ant = tem && await Dados.imagem(c.id + "_ant");
    ac.append(bt(tem ? "Desenhar outra vez" : "Desenhar", tenta(() => desenhar([c.id]))), ...(tem ? [bt("Qualidade máxima", tenta(() => desenhar([c.id], MAXIMA)))] : []),
      ...(ant ? [bt("Trocar com a anterior", tenta(async () => { const a = await Dados.imagem(c.id); await Dados.porImagem(c.id, ant); await Dados.porImagem(c.id + "_ant", a); cx.replaceWith(cartao(c, i)); }))] : []));
  }).catch(falha);
  if (i >= 0) { falasDe(c, falas); cx.append(falas); }
  cx.append(el("details", {}, el("summary", { textContent: "Mudar o desenho" }), el("div", { className: "g" }, campo("O que acontece", c, "descricao", { rows: 3 }),
    bt("Atualizar a instrução com este texto", tenta(async () => { c.cena = cena.value = await reescreverCena(L, c); await gravar(); }, "A escrever…")), el("label", {}, "Instrução do desenho, em inglês", cena),
    el("div", {}, el("p", { className: "nota", style: "margin:0", textContent: "Quem aparece" }), L.personagens.map(p => el("label", { className: "esc" }, el("input", { type: "checkbox", checked: c.personagens.includes(p.nome), onchange(e) { c.personagens = e.target.checked ? [...c.personagens, p.nome] : c.personagens.filter(n => n !== p.nome); mudou(); } }), p.nome))),
    i >= 0 && el("div", { className: "dois" }, opc("Formato", c, "formato", [["alto", "Alto"], ["quadrado", "Quadrado"], ["largo", "Largo"]]), opc("Espaço a seguir", c, "pausa", [["curta", "Curto"], ["normal", "Normal"], ["longa", "Longo"]])),
    i >= 0 && el("div", { className: "ac" }, i > 0 && bt("Subir", () => mover(i, -1)), i < L.cenas.length - 1 && bt("Descer", () => mover(i, 1)), bt("Nova vinheta a seguir", () => { L.cenas.splice(i + 1, 0, limparCena({})); refazer(L.cenas[i + 1].id); }), L.cenas.length > 1 && dupla("Apagar vinheta", async () => { L.cenas.splice(i, 1); await Dados.tirarImagem(c.id); refazer(); })))));
  return cx;
}
const mover = (i, d) => { const [c] = L.cenas.splice(i, 1); L.cenas.splice(i + d, 0, c); refazer(c.id); };
function refazer(id) { gravar().then(vinhetas).then(() => { const e = id && E.querySelector(`[data-cena="${id}"]`); if (e) e.scrollIntoView(); barra(); }).catch(falha); }
function dupla(x, f) { let a = 0; return bt(x, tenta(async b => { if (Date.now() - a > 4000) { a = Date.now(); b.textContent = "Carregue de novo para apagar"; setTimeout(() => { b.textContent = x; }, 4000); return; } await f(); })); }
function vinhetas() { E.replaceChildren(el("div", { className: "g" }, el("p", { className: "nota", style: "margin:0", textContent: "A qualidade máxima demora mais e gasta cerca de 13 desenhos normais. Guarde-a para a capa e para as vinhetas difíceis." }),
    bt("Verificar o livro todo", tenta(async b => { let n = 0, m = 0; const l = L, cs = []; for (const c of cenasDe(l)) if (await Dados.imagem(c.id)) cs.push(c); if (!cs.length) throw new Erro("Ainda não há desenhos para verificar."); await garantirLocal(l); try { for (const c of cs) { b.textContent = `A verificar ${++n} de ${cs.length}…`; await reverCena(l, c); if (c.alerta) m++; } } finally { await Dados.guardar(l); } if (L !== l) return; if (vista === "livro" && aba === "vin") vinhetas(); const maus = cs.filter(c => c.alerta).map(c => c === l.capa ? "capa" : l.cenas.indexOf(c) + 1); aviso(m ? "Vinhetas a rever: " + maus.join(", ") + "." : "Está tudo certo: personagens, cenários e papéis."); }, "A verificar…")), L.cenas.concat(L.capa).some(c => c.alerta) && bt(`Desenhar outra vez as que estão a rever (${cenasDe(L).filter(c => c.alerta).length})`, tenta(() => desenhar(cenasDe(L).filter(c => c.alerta).map(c => c.id)))), cartao(L.capa, -1), L.cenas.map(cartao))); }
const cartaoPers = p => {
    const um = cartaoPers, soLer = p.elenco && !L.soElenco;
    const im = el("img", { alt: "Imagem de " + p.nome }), ac = el("div", { className: "ac" }), f = el("input", { type: "file", accept: "image/*", hidden: true, onchange: tenta(async () => { const x = f.files[0]; if (!x) return; const j = await comoJpeg(x, 1024); await Dados.porImagem("p" + p.id, j); await Dados.porImagem("o" + p.id, j); p.neutro = p.criado = false; await gravar(); troca(); }) });
    if (soLer) { foto("p" + p.id, im).then(tem => { if (!tem) im.replaceWith(el("i")); ac.append(el("p", { className: "nota", style: "margin:0", textContent: p.neutro ? "Do elenco fixo, com retrato pronto." : "Do elenco fixo, ainda sem retrato neutro." }), bt("Editar no elenco", () => abrirElenco().catch(falha))); }).catch(falha); return el("div", { className: "cx", "data-p": p.id }, el("h3", { textContent: p.nome }), el("div", { className: "ret" }, im, ac)); }
    const cx = el("div", { className: "cx", "data-p": p.id }, L.soElenco ? campo("Nome", p, "nome", { maxLength: 60 }) : el("h3", { textContent: p.nome }), el("p", { className: "nota", style: "margin:0", textContent: p.neutro ? "Retrato pronto. Todos os desenhos seguem esta imagem." : "Ainda sem retrato neutro." }), el("div", { className: "ret" }, im, ac), f, campo("Aspeto, em inglês", p, "visual", { rows: 4, maxLength: 500 }), campo("Papel na história", p, "papel", { rows: 2, maxLength: 300 }));
    const troca = () => cx.replaceWith(um(p));
    const retrato = m => tenta(async () => { Native.working(true); try { await desenharRetrato(L, p, m); } finally { Native.working(!!TR); } troca(); barra(); }, "A desenhar…");
    foto("p" + p.id, im).then(async tem => { const org = p.neutro && !p.criado && await Dados.imagem("o" + p.id); if (!tem) im.replaceWith(el("i")); ac.append(bt(tem ? "Mudar imagem" : "Escolher imagem", () => f.click()), bt(p.neutro ? "Repetir retrato" : tem ? "Criar retrato neutro" : "Criar retrato", retrato()), tem && bt("Retrato em qualidade máxima", retrato(MAXIMA)) || "",
      org ? bt("Voltar à imagem original", tenta(async () => { await Dados.porImagem("p" + p.id, org); p.neutro = false; await gravar(); troca(); })) : "",
      L.soElenco ? dupla("Tirar do elenco", async () => { L.personagens = L.personagens.filter(q => q !== p); await Dados.tirarElenco(p); elenco(); }) : bt("Juntar ao elenco fixo", tenta(async () => { if ((await Dados.elenco()).some(q => chaveNome(q.nome) === chaveNome(p.nome))) throw new Erro("Já há uma personagem com esse nome no elenco."); p.elenco = true; await Dados.porElenco(p); await gravar(); troca(); })),
      tem && bt("Ler aspeto da imagem", tenta(async () => { p.visual = await lerAspeto(await Dados.imagem("p" + p.id)); await gravar(); troca(); }, "A ler…")) || ""); }).catch(falha);
    if (!L.soElenco) Dados.elenco().then(e => { const livres = e.filter(q => !L.personagens.some(r => r.id === q.id)); if (livres.length) cx.append(el("label", {}, "Usar uma do elenco em vez desta", el("select", { onchange: tenta(async s => { const q = livres.find(x => x.id === s.value); if (!q) return; await Dados.tirarImagem("p" + p.id); await Dados.tirarImagem("o" + p.id); Object.assign(p, { id: q.id, visual: q.visual, neutro: q.neutro, criado: q.criado, elenco: true }); await gravar(); personagens(); }) }, el("option", { value: "", textContent: "Escolher" }), livres.map(q => el("option", { value: q.id, textContent: q.nome }))))); }).catch(falha);
    return cx;
};
function personagens() {
  E.replaceChildren(el("div", { className: "g" }, el("p", { style: "margin:0", textContent: "A imagem de cada personagem é seguida em todos os desenhos, mesmo quando aparecem várias juntas. Se não escolher nenhuma, a app cria um retrato." }),
    el("p", { className: "nota", style: "margin:0", textContent: "Crie o retrato neutro de cada uma e repita até gostar, antes de desenhar o livro. Parte sempre da sua imagem original, e é ele que mantém a personagem igual do princípio ao fim." }), L.personagens.map(cartaoPers)));
}
function mais() {
  const exp = (x, f, ext, tipo, part) => bt(x, tenta(async b => { await gravar(); const bl = await f(L, (i, n) => { b.textContent = `A preparar ${i + 1} de ${n}…`; }); await entregar(bl, (L.titulo.replace(/[\\/:*?"<>|]/g, " ").trim() || "Livro") + ext, tipo, !!part); aviso(part ? "" : "Guardado na pasta Transferências/MangaStudio."); }, "A preparar…"), "cheio");
  E.replaceChildren(el("div", { className: "g" }, campo("Título", L, "titulo", { maxLength: 90, depois: () => { $("tit").textContent = L.titulo; } }), campo("Autor", L, "autor", { maxLength: 60 }), campo("Onde se passa, em inglês", L, "local", { rows: 5, maxLength: 500 }), el("p", { className: "nota", textContent: "Vale para todos os desenhos. Se ficar vazio, a app lê-o da história." }),
    opc("Estilo dos desenhos", L, "estilo", Object.entries(ESTILOS).map(([k, v]) => [k, v[0]])), el("p", { className: "nota", textContent: "Se mudar o estilo, desenhe outra vez as vinhetas que já tinha." }), el("label", { className: "esc" }, el("input", { type: "checkbox", checked: L.verificar !== false, onchange(e) { L.verificar = e.target.checked; mudou(); } }), "Verificar cada desenho"), el("p", { className: "nota", textContent: "O Gemini procura personagens diferentes dos retratos, escrita noutro alfabeto e cenários trocados. Se encontrar, a app desenha a vinheta mais uma vez." }), opc("Fundo entre vinhetas", L, "fundo", [["branco", "Branco"], ["preto", "Preto"]]),
    el("h2", { style: "margin-top:10px", textContent: "Guardar e partilhar" }), exp("Guardar em PDF contínuo", criarPdf, ".pdf", "application/pdf"), exp("Partilhar o PDF", criarPdf, ".pdf", "application/pdf", true), exp("Guardar imagens para publicar (ZIP)", criarZip, ".zip", "application/zip"), exp("Guardar cópia do livro", criarCopia, ".mangastudio.json", "application/json"),
    el("p", { className: "nota", textContent: "A cópia permite voltar a editar o livro noutro telemóvel. Se desinstalar a app, os livros sem cópia perdem-se." }),
    dupla("Apagar este livro", async () => { if (TR && TR.l.id === L.id) throw new Erro("Pare primeiro os desenhos deste livro."); clearTimeout(gravador); const l = L; L = null; await Dados.apagar(l); await ir("inicio"); })));
}

// Na leitura, as barras escondem-se ao deslizar para baixo e voltam ao subir ou ao tocar.
let ultY = 0;
addEventListener("scroll", () => { const y = scrollY, le = vista === "livro" && aba === "ler"; if (!le || y < 120 || y < ultY - 12) document.body.classList.remove("limpo"); else if (y > ultY + 12) document.body.classList.add("limpo"); if (Math.abs(y - ultY) > 12) ultY = y; }, { passive: true });
E.addEventListener("click", () => { if (vista === "livro" && aba === "ler") document.body.classList.toggle("limpo"); });

// ---------- desenhar em fila ----------
async function desenhar(ids, modelo) {
  await gravar(); if (TR && TR.l.id !== L.id) throw new Erro("Já está a desenhar outro livro. Espere que acabe ou pare-o.");
  if (TR) { ids.forEach(i => TR.fila.push([i, modelo])); TR.total += ids.length; return barra(); }
  TR = { l: L, fila: ids.map(i => [i, modelo]), total: ids.length, feitos: 0, parar: false, falhas: 0 }; Native.working(true); barra();
  trabalhar().catch(falha);
}
async function trabalhar() {
  const T = TR; let fim = "";
  try {
    while (T.fila.length && !T.parar) {
      const [id, modelo] = T.fila.shift(), l = L && L.id === T.l.id ? L : T.l, c = cenasDe(l).find(c => c.id === id); T.l = l;
      if (c) try { await desenharCena(l, c, modelo, m => { T.nota = m; barra(); }); T.nota = ""; await mostrar(id); } catch (e) { if (e.tipo !== "cena") throw e; T.falhas++; fim = `${c === l.capa ? "A capa" : "A vinheta " + (l.cenas.indexOf(c) + 1)} ficou por desenhar. ${e.message}`; }
      T.feitos++; barra();
    }
  } catch (e) { TR = null; Native.working(false); await barra(); return falha(e); }
  TR = null; Native.working(false); await barra(); if (fim) aviso(fim);
}
async function mostrar(id) {
  if (!L || L.id !== TR.l.id || vista !== "livro") return;
  const i = L.cenas.findIndex(c => c.id === id);
  if (aba === "ler") { const e = E.querySelector(`[data-i="${i}"]`); if (e && !e.hasAttribute("data-esp")) await pintar(e); }
  if (aba === "vin") { const e = E.querySelector(`[data-cena="${id}"]`); if (e && !e.contains(document.activeElement)) e.replaceWith(cartao(cenasDe(L)[i + 1], i)); }
}
async function barra() {
  const B = $("barra"), x = B.firstElementChild, a = $("b1"), b = $("b2"); b.hidden = true;
  if (TR) { B.hidden = false; x.textContent = TR.parar ? "A acabar o desenho atual…" : `A desenhar ${Math.min(TR.feitos + 1, TR.total)} de ${TR.total}. ${TR.nota || ""}`; a.textContent = "Parar"; a.disabled = TR.parar; a.onclick = () => { TR.parar = true; barra(); }; return; }
  B.hidden = true; if (vista !== "livro") return; const l = L, falta = [];
  for (const c of cenasDe(l)) if (!await Dados.imagem(c.id)) falta.push(c.id);
  if (L !== l || TR || vista !== "livro" || !falta.length) return;
  const resto = Math.max(0, Math.floor((LIMITE - gasto()) / 130)); B.hidden = false; a.disabled = false;
  x.textContent = `${falta.length === 1 ? "Falta 1 desenho" : `Faltam ${falta.length} desenhos`}. Hoje ainda dá para cerca de ${resto}.`; a.textContent = "Desenhar tudo"; a.onclick = tenta(async () => { const sem = l.personagens.filter(p => !p.neutro).map(p => p.nome); if (sem.length && !l.avisado) { l.avisado = true; await gravar(); await ir("livro", "pers"); return aviso(`Para as personagens ficarem iguais em todo o livro, crie primeiro o retrato neutro de: ${sem.join(", ")}. Se preferir avançar já, carregue outra vez em “Desenhar tudo”.`); } await desenhar(falta); });
}
window.addEventListener("unhandledrejection", e => falha(e.reason || new Error("Erro inesperado")));
if (navigator.storage && navigator.storage.persist) navigator.storage.persist();
ir(Native.get("gemini") || Native.get("cf_chave") ? "inicio" : "def").catch(falha);
