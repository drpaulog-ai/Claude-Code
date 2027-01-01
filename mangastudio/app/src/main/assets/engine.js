"use strict";
// Dados (IndexedDB), rede (Native), guião (Gemini), desenhos (Cloudflare FLUX.2) e montagem da tira.
const novoId = () => Array.from(crypto.getRandomValues(new Uint8Array(6)), b => b.toString(16).padStart(2, "0")).join("");
class Erro extends Error { constructor(m, tipo) { super(m); this.tipo = tipo || ""; } }

// ---------- dados ----------
let _db;
const db = () => _db || (_db = new Promise((ok, ko) => {
  const r = indexedDB.open("mangastudio", 2);
  r.onupgradeneeded = () => { const d = r.result, tem = d.objectStoreNames; if (!tem.contains("livros")) d.createObjectStore("livros", { keyPath: "id" }); if (!tem.contains("imagens")) d.createObjectStore("imagens"); if (!tem.contains("elenco")) d.createObjectStore("elenco", { keyPath: "id" }); };
  r.onsuccess = () => ok(r.result);
  r.onerror = () => ko(new Erro("Não foi possível abrir os dados da app."));
}));
async function tx(loja, modo, f) {
  const t = (await db()).transaction(loja, modo), r = f(t.objectStore(loja));
  return new Promise((ok, ko) => { t.oncomplete = () => ok(r && r.result); t.onerror = t.onabort = () => ko(new Erro("Não foi possível guardar. O telemóvel pode estar sem espaço.")); });
}
const Dados = {
  livros: () => tx("livros", "readonly", s => s.getAll()).then(l => l.sort((a, b) => b.data - a.data)),
  elenco: () => tx("elenco", "readonly", s => s.getAll()).then(l => l.sort((a, b) => a.ordem - b.ordem)),
  porElenco: p => tx("elenco", "readwrite", s => s.put({ id: p.id, nome: p.nome, papel: p.papel, visual: p.visual, neutro: !!p.neutro, criado: !!p.criado, ordem: p.ordem || Date.now(), elenco: true })),
  async tirarElenco(p) { // as imagens ficam se algum livro ainda usar esta personagem
    await tx("elenco", "readwrite", s => s.delete(p.id));
    if (!(await this.livros()).some(l => l.personagens.some(q => q.id === p.id))) { await this.tirarImagem("p" + p.id); await this.tirarImagem("o" + p.id); }
  },
  guardar: l => { if (l.soElenco) return Promise.all(l.personagens.map(p => Dados.porElenco(p))); l.data = Date.now(); return tx("livros", "readwrite", s => s.put(structuredClone(l))); },
  imagem: k => tx("imagens", "readonly", s => s.get(k)),
  porImagem: (k, b) => tx("imagens", "readwrite", s => s.put(b, k)),
  tirarImagem: k => tx("imagens", "readwrite", s => s.delete(k)),
  async apagar(l) {
    for (const c of cenasDe(l)) { await this.tirarImagem(c.id); await this.tirarImagem(c.id + "_ant"); }
    const fixas = new Set((await this.elenco()).map(p => p.id));
    for (const p of l.personagens) if (!fixas.has(p.id)) { await this.tirarImagem("p" + p.id); await this.tirarImagem("o" + p.id); }
    await tx("livros", "readwrite", s => s.delete(l.id));
  }
};
/** As personagens do elenco fixo têm o mesmo id em todos os livros: o retrato e o aspeto vêm sempre de lá. */
async function ligar(l) {
  if (l.soElenco) return l;
  const e = new Map((await Dados.elenco()).map(p => [p.id, p]));
  for (const p of l.personagens) { const f = e.get(p.id); p.elenco = !!f; if (f) { p.visual = f.visual; p.neutro = f.neutro; p.criado = f.criado; } }
  return l;
}
const chaveNome = s => s.normalize("NFD").replace(/[^a-z0-9 ]/gi, "").toLowerCase().replace(/\s+/g, " ").trim();
const cenasDe = l => [l.capa, ...l.cenas];

// ---------- rede ----------
const espera = new Map();
window.onNative = (id, tipo, d) => { const e = espera.get(id); if (!e) return; espera.delete(id); tipo === "done" ? e.ok(d) : e.ko(new Erro("Sem ligação à internet, ou a ligação caiu.", "rede")); };
function nativo(f) { const id = novoId(); return new Promise((ok, ko) => { espera.set(id, { ok, ko }); f(id); }); }
const http = (metodo, url, cab, corpo, partes) => nativo(id => Native.http(id, metodo, url, JSON.stringify(cab), corpo || "", partes ? JSON.stringify(partes) : ""));
const pausa = ms => new Promise(r => setTimeout(r, ms));
const b64 = blob => new Promise((ok, ko) => { const r = new FileReader(); r.onload = () => ok(r.result.split(",")[1]); r.onerror = ko; r.readAsDataURL(blob); });
const deB64 = (s, tipo) => { const b = atob(s), a = new Uint8Array(b.length); for (let i = 0; i < b.length; i++) a[i] = b.charCodeAt(i); return new Blob([a], { type: tipo }); };

async function comoJpeg(blob, max, q = 0.92) {
  const u = URL.createObjectURL(blob);
  try {
    const m = new Image(); m.src = u;
    try { await m.decode(); } catch { throw new Erro("Não consegui abrir essa imagem. Use PNG, JPG ou WEBP."); }
    const s = Math.min(1, max / Math.max(m.naturalWidth, m.naturalHeight)), c = document.createElement("canvas");
    c.width = Math.round(m.naturalWidth * s); c.height = Math.round(m.naturalHeight * s);
    const x = c.getContext("2d"); x.fillStyle = "#fff"; x.fillRect(0, 0, c.width, c.height); x.imageSmoothingQuality = "high"; x.drawImage(m, 0, 0, c.width, c.height);
    return await new Promise(r => c.toBlob(r, "image/jpeg", q));
  } finally { URL.revokeObjectURL(u); }
}

// ---------- livro ----------
const TIPOS = ["fala", "pensamento", "grito", "narracao"], FORMATOS = { alto: [832, 1216], quadrado: [1024, 1024], largo: [1216, 832] }, LUGARES = ["auto", "cima", "baixo"];
const t = (v, n = 600) => String(v ?? "").trim().slice(0, n), um = (v, l, d) => l.includes(v) ? v : d;
const idOk = i => /^[a-f0-9]{12}$/.test(i || "") ? i : novoId();
function limparCena(c) {
  c = c || {};
  return { id: idOk(c.id), descricao: t(c.descricao), cena: t(c.cena, 1400), personagens: (c.personagens || []).map(x => t(x, 60)).slice(0, 4),
    formato: um(c.formato, Object.keys(FORMATOS), "quadrado"), pausa: um(c.pausa, ["curta", "normal", "longa"], "normal"), alerta: t(c.alerta, 300),
    falas: (c.falas || []).map(f => ({ quem: t(f.quem, 60), texto: t(f.texto, 220), tipo: um(f.tipo, TIPOS, "fala"), lugar: um(f.lugar, LUGARES, "auto") })).filter(f => f.texto).slice(0, 5) };
}
function limparLivro(l) {
  return { id: idOk(l.id), data: Date.now(), titulo: t(l.titulo, 90) || "Sem título", autor: t(l.autor, 60), argumento: t(l.argumento, 30000), local: t(l.local, 500),
    estilo: ESTILOS[l.estilo] ? l.estilo : "manhwa", verificar: l.verificar !== false, fundo: um(l.fundo, ["branco", "preto"], "branco"), capa: { ...limparCena(l.capa), formato: "alto", falas: [] },
    personagens: (l.personagens || []).map(p => ({ id: idOk(p.id), nome: t(p.nome, 60), papel: t(p.papel, 300), visual: t(p.visual, 500), neutro: !!p.neutro, criado: !!p.criado, elenco: !!p.elenco })).slice(0, 12),
    cenas: (l.cenas || []).map(limparCena).slice(0, 80) };
}

// ---------- Gemini ----------
const MODELOS = ["gemini-flash-latest", "gemini-flash-lite-latest"];
const S = { type: "STRING" }, L_ = x => ({ type: "ARRAY", items: x }), O = p => ({ type: "OBJECT", properties: p, required: Object.keys(p) }), En = l => ({ type: "STRING", enum: l });
const ESQ_CENA = O({ descricao: S, cena: S, personagens: L_(S), formato: En(Object.keys(FORMATOS)), pausa: En(["curta", "normal", "longa"]), falas: L_(O({ quem: S, texto: S, tipo: En(TIPOS) })) });
const ESQ_LIVRO = O({ titulo: S, local: S, personagens: L_(O({ nome: S, papel: S, visual: S })), capa: O({ descricao: S, cena: S, personagens: L_(S) }), cenas: L_(ESQ_CENA) });
const REGRA_CENA = `"cena" é a instrução para o modelo de desenho, em inglês corrente, 2 a 4 frases concretas: enquadramento (close-up, upper body, full body, wide shot, low angle...), quem aparece, pelo nome exato, e em que lado, a ação, a expressão da cara, os objetos, o local com móveis e fundo, a luz. Não descrevas cabelo, roupa nem feições das personagens da lista, porque isso é acrescentado à parte. Nunca chames "small", "little" ou "tiny" a um adulto: uma diferença de altura escreve-se "a head shorter, but an adult". O modelo não vê as outras vinhetas: diz sempre em que sítio se passa esta, com os mesmos móveis das anteriores. Nunca peças texto, letras, balões nem onomatopeias na imagem. Jornais, folhas, cartas, placas, calendários e ecrãs descrevem-se sem escrita ("blank sheets", "a blank name plate", "a newspaper seen from behind").`;
const REGRA_LOCAL = `em inglês, 2 ou 3 frases para o modelo de desenho: país e cidade, época, que tipo de sítio é o cenário principal e os móveis e materiais que lá há sempre, e como são em geral as pessoas de fundo nesse país. Se o argumento não disser onde se passa, deduz pelos nomes e pela língua.`;
const elencoTexto = e => e.length ? `
ELENCO FIXO DA SÉRIE: quando a história falar destas pessoas ou coisas, mesmo por uma alcunha ou pelo cargo, usa exatamente o nome indicado em personagens[].nome, em cenas[].personagens e em falas[].quem. Copia o visual sem o mudar e não inventes outra versão delas. Só entram em personagens as que aparecem nesta história.
${JSON.stringify(e.map(p => ({ nome: p.nome, papel: p.papel, visual: p.visual })))}
` : "";
const guiaoTexto = (arg, n, e = []) => `És argumentista de webtoons e manhwas, lidos no telemóvel a deslizar para baixo. Transforma o argumento num episódio completo com ${n} vinhetas (mais ou menos 2).
Regras:
- titulo, papel, descricao e falas em português europeu. Falas curtas, até 16 palavras, no máximo 3 por vinheta. Algumas vinhetas não têm falas.
- tipo: fala, pensamento, grito ou narracao. Em narracao, quem fica vazio.
- formato: alto (momentos de impacto, corpo inteiro), quadrado (conversas), largo (cenários, pormenores). Varia.
- pausa: espaço depois da vinheta. curta em diálogo rápido, normal, longa antes de uma mudança de cena ou de uma revelação.
- local: ${REGRA_LOCAL}
- personagens[].visual: em inglês, aparência fixa e concreta: idade, altura e corpo, cabelo, olhos, feições, roupa com cores, um acessório distintivo. Silhuetas e cores bem diferentes entre si. Nos adultos, a idade em anos e sinais dela na cara (rugas, linhas de expressão).
- ${REGRA_CENA}
- cenas[].personagens: nomes exatos de quem se vê, no máximo 3. Alterna planos de grupo com planos individuais.
- Começa por situar o lugar e termina a história na última vinheta. Conteúdo adequado a todos os públicos.
${elencoTexto(e)}
ARGUMENTO:
${arg}`;

async function gemini(partes, esquema, modelos = MODELOS) {
  const chave = Native.get("gemini");
  if (!chave) throw new Erro("Falta a chave do Gemini.", "config");
  let ultimo = new Erro("O Gemini não respondeu.");
  for (const m of modelos) {
    let r;
    try { r = await http("POST", `https://generativelanguage.googleapis.com/v1beta/models/${m}:generateContent`, { "Content-Type": "application/json", "x-goog-api-key": chave }, JSON.stringify({ contents: [{ role: "user", parts: partes }], generationConfig: { responseMimeType: "application/json", responseSchema: esquema } })); }
    catch (e) { ultimo = e; continue; }
    let d = {}; try { d = JSON.parse(r.body); } catch { }
    if (r.status === 200) {
      const c = (d.candidates || [{}])[0], x = ((c.content || {}).parts || []).filter(p => !p.thought).map(p => p.text || "").join("");
      if (c.finishReason === "MAX_TOKENS") throw new Erro("O guião ficou demasiado longo. Escolha um tamanho menor.");
      if (!x) throw new Erro("O Gemini não devolveu resposta. Pode ter recusado o tema: experimente reformular.");
      try { return JSON.parse(x); } catch { ultimo = new Erro("O Gemini devolveu uma resposta incompleta. Tente outra vez."); continue; }
    }
    const msg = (d.error || {}).message || "";
    if (r.status === 401 || r.status === 403 || /API key/i.test(msg)) throw new Erro("O Gemini recusou a chave. Confirme-a nas Definições.", "config");
    ultimo = new Erro(r.status === 429 ? "Limite gratuito do Gemini atingido. Espere um minuto ou tente amanhã." : r.status === 503 ? "O Gemini está sobrecarregado. Tente daqui a uns minutos." : `Erro ${r.status} do Gemini. ${msg.slice(0, 160)}`);
  }
  throw ultimo;
}
const criarGuiao = async (arg, n, extra, elenco = []) => {
  const l = limparLivro({ ...await gemini([{ text: guiaoTexto(arg, n, elenco) }], ESQ_LIVRO), argumento: arg, ...extra, id: "" });
  if (!l.cenas.length) throw new Erro("O guião veio vazio. Tente outra vez.");
  const fixo = new Map(elenco.map(p => [chaveNome(p.nome), p])), novo = n => (fixo.get(chaveNome(n)) || { nome: n }).nome, visto = new Set();
  l.personagens = l.personagens.map(p => { const f = fixo.get(chaveNome(p.nome)); return f ? { ...f, elenco: true } : p; }).filter(p => !visto.has(p.id) && visto.add(p.id));
  for (const c of cenasDe(l)) { c.personagens = c.personagens.map(novo); for (const f of c.falas) f.quem = novo(f.quem); }
  return l;
};
const reescreverCena = (l, c) => gemini([{ text: `Escreve a instrução de desenho de uma vinheta de banda desenhada. ${REGRA_CENA}\nDADOS: ` + JSON.stringify({ local: l.local, personagens_na_vinheta: c.personagens, papeis: l.personagens.map(p => [p.nome, p.papel]), descricao: c.descricao, falas: c.falas.map(f => f.texto), instrucao_anterior: c.cena }) }], O({ cena: S })).then(r => t(r.cena, 1400));
const lerAspeto = async blob => t((await gemini([{ text: "Descreve a personagem principal desta imagem para a voltar a desenhar sempre igual. Responde em inglês, numa só frase com vírgulas: idade aparente, corpo, cabelo, olhos, feições, roupa com cores, acessórios. Não descrevas pose, expressão, fundo nem efeitos, e não identifiques a pessoa nem a personagem." }, { inlineData: { mimeType: "image/jpeg", data: await b64(blob) } }], O({ visual: S }))).visual, 500);

/** Livros feitos antes de haver "local" ganham-no na primeira vez que se desenha. */
async function garantirLocal(l) {
  if (l.local || l.soElenco || !l.argumento) return;
  try { l.local = t((await gemini([{ text: `Diz onde se passa esta história. local: ${REGRA_LOCAL}\nARGUMENTO:\n${l.argumento}` }], O({ local: S }))).local, 500); } catch { } // sem quota do Gemini, tenta na vinheta seguinte
}
const SEM_ESCRITA = "Every sheet of paper, newspaper, sign, name plate, label and computer monitor is completely blank or shows only soft grey horizontal lines, with no writing of any kind.";
/** Compara um desenho com as imagens das personagens e procura escrita inventada e cenários trocados. Devolve {ok, problema, correcao}. */
async function verificar(l, c, ps, retratos, desenho) {
  const im = async b => ({ inlineData: { mimeType: "image/jpeg", data: await b64(await comoJpeg(b, 768, 0.85)) } });
  const partes = [{ text: `Verificas a continuidade de uma banda desenhada. ${ps.length ? `Primeiro vêm as imagens de referência das personagens, por esta ordem: ${ps.map(p => `${p.nome} (${p.visual})`).join("; ")}. A última imagem é a vinheta nova. Confirma se cada personagem da vinheta é claramente a mesma: idade aparente, proporções do corpo, cabelo, barba, feições, roupa e cores. Pose, expressão, ângulo, luz e partes tapadas podem mudar e não são erros. Assinala só diferenças que um leitor notaria, como parecer criança, outra cor de roupa, barba a mais, cabelo diferente ou uma personagem em falta ou repetida.` : "A imagem é a vinheta nova e não tem personagens da lista: põe ok a true."} problema: uma frase curta em português europeu sobre as personagens, vazia se estiver bem. correcao: uma ou duas frases em inglês para o modelo de desenho, a dizer como cada personagem errada deve ser, vazia se estiver bem. escrita: true só se na vinheta nova se virem, em jornais, papéis, placas, ecrãs ou noutro sítio, letras coreanas, chinesas, japonesas ou de outro alfabeto que não o latino, mesmo inventadas. sitio: true só se o cenário for claramente de outro tipo de sítio, como uma cozinha em vez de um escritório. O sítio certo é o desta cena: ${c.cena || c.descricao}${l.local ? ` Cenário geral da história: ${l.local}` : ""} Na dúvida, false.` }];
  for (const r of retratos) partes.push(await im(r));
  partes.push(await im(desenho));
  const BO = { type: "BOOLEAN" }, r = await gemini(partes, O({ ok: BO, problema: S, correcao: S, escrita: BO, sitio: BO }), [...MODELOS].reverse()), mal = ps.length && !r.ok;
  return { ok: !mal && !r.escrita && !r.sitio,
    problema: t([mal && (r.problema || "As personagens não estão iguais às imagens de base."), r.escrita && "Há escrita noutro alfabeto.", r.sitio && "O cenário parece ser outro sítio."].filter(Boolean).join(" "), 300),
    correcao: t([r.escrita && SEM_ESCRITA, r.sitio && "The background must clearly be the place described in the scene and setting, with its usual furniture, and nothing from a kitchen, cafe or shop unless the scene says so.", mal && r.correcao].filter(Boolean).join(" "), 800) };
}

// ---------- desenhos ----------
const ESTILOS = {
  manhwa: ["Manhwa moderno", "Modern full-color digital comic illustration, clean crisp lineart, soft cel shading, natural colors, cinematic lighting, detailed background"],
  comic: ["Banda desenhada", "Full-color comic book illustration, bold black ink outlines, cel shading, expressive faces, natural saturated colors, dynamic composition, detailed background"],
  suave: ["Suave e pastel", "Full-color slice-of-life comic illustration, delicate lineart, pastel watercolor tones, warm soft light, detailed cozy background"],
  manga: ["Manga a preto e branco", "Black and white comic illustration, clean ink lineart, screentone shading, high contrast, no color, detailed background"]
};
const LIMITE = 10000, NORMAL = "flux-2-klein-4b", MAXIMA = "flux-2-klein-9b";
// Custos publicados pela Cloudflare (neurons): saída mínima de 1 MP, mais 0,25 MP por imagem de referência.
const custo = (modelo, refs) => modelo === MAXIMA ? 1363.6 + refs * 45.5 : 104.2 + refs * 5.4;
const dia = () => new Date().toISOString().slice(0, 10);
const gasto = () => { const [d, n] = (Native.get("gasto") || "").split("|"); return d === dia() ? +n || 0 : 0; };
const gastar = n => Native.set("gasto", dia() + "|" + Math.round(gasto() + n));

async function cloudflare(modelo, prompt, w, h, refs) {
  const conta = Native.get("cf_conta"), chave = Native.get("cf_chave");
  if (!conta || !chave) throw new Erro("Faltam os dados da Cloudflare.", "config");
  const partes = [{ name: "prompt", value: prompt }, { name: "width", value: String(w) }, { name: "height", value: String(h) }, { name: "seed", value: String(Math.floor(Math.random() * 2 ** 31)) }];
  for (let i = 0; i < refs.length; i++) partes.push({ name: "input_image_" + i, mime: "image/jpeg", data: await b64(await comoJpeg(refs[i], 504)) });
  for (let volta = 0; ; volta++) {
    let r;
    try { r = await http("POST", `https://api.cloudflare.com/client/v4/accounts/${conta}/ai/run/@cf/black-forest-labs/${modelo}`, { Authorization: "Bearer " + chave }, "", partes); }
    catch (e) { if (volta < 2) { await pausa(4000); continue; } throw e; }
    let d = {}; try { d = JSON.parse(r.body); } catch { }
    const img = (d.result || {}).image || d.image;
    if (r.status === 200 && img) { gastar(custo(modelo, refs.length)); const s = img.replace(/^data:[^,]*,/, ""); return comoJpeg(deB64(s, s.startsWith("iVBOR") ? "image/png" : "image/jpeg"), 1600, 0.93); }
    const msg = (d.errors || []).map(e => e.message).join(" ") || "";
    if (r.status === 401 || r.status === 403 || (r.status === 400 || r.status === 404) && /authenticat|route|account|object identifier/i.test(msg)) throw new Erro("A Cloudflare recusou o acesso. Confirme o ID da conta e a chave nas Definições.", "config");
    if (/neuron|daily free|allocation/i.test(msg)) { Native.set("gasto", dia() + "|" + LIMITE); throw new Erro("Os desenhos grátis de hoje acabaram. Voltam à meia-noite (hora UTC). O que já está feito fica guardado.", "limite"); }
    if (/nsfw|flagged|moderat|safety/i.test(msg)) throw new Erro("O filtro de conteúdos recusou esta cena. Reescreva a instrução do desenho.", "cena");
    if (volta < 2 && (r.status === 429 || r.status >= 500 || r.status === 408)) { await pausa(5000 * (volta + 1)); continue; }
    throw new Erro(`A Cloudflare não fez o desenho (erro ${r.status}). ${msg.slice(0, 180)}`, r.status === 400 ? "cena" : "");
  }
}
async function testarCloudflare(conta, chave) {
  const r = await http("GET", `https://api.cloudflare.com/client/v4/accounts/${conta}/ai/models/search?per_page=1`, { Authorization: "Bearer " + chave });
  if (r.status !== 200) throw new Erro("A Cloudflare não aceitou estes dados. Confirme o ID da conta e a chave.");
}
const SEM_TEXTO = "One single illustration filling the whole frame. No text, no letters, no speech bubbles, no captions, no watermark, no panel borders.";
const TEM_PAPEL = /paper|document|letter|folder|sign|plate|plaque|calendar|poster|book|screen|monitor|display|note|form\b|forms|label|card|photo|file|ticket|certificate|report|list|receipt|map\b|envelope|magazine/i;
const presentes = (l, c) => c.personagens.map(n => l.personagens.find(p => p.nome.toLowerCase() === n.toLowerCase())).filter((p, i, a) => p && a.indexOf(p) === i).slice(0, 4);
/** Frase que fixa a idade, porque os modelos rejuvenescem as personagens mais baixas. */
function idade(p) { const n = +(/(\d{1,3})[- ]years?[- ]old/i.exec(p.visual) || [])[1]; return n >= 18 ? ` ${p.nome} is an adult who looks ${n} years old, with an adult face, adult head and adult body proportions, never a child or teenager.` : n ? ` ${p.nome} looks ${n} years old.` : ""; }
function promptCena(l, c, comRef, caras = [], correcao = "") {
  const ps = presentes(l, c);
  const quem = ps.map(p => { const i = comRef.indexOf(p.id); const k = caras.indexOf(p.id); return `${p.nome}${i >= 0 ? ` is the ${coisa(p) ? "object" : "person"} in reference image ${i}${k >= 0 ? `, with a face close-up in reference image ${comRef.length + k}` : ""}` : ""}: ${p.visual}.${idade(p)}`; }).join(" ");
  const fiel = comRef.length ? " Character consistency is the top priority. Keep each character's face, hairstyle, facial hair, age, body type, clothes and clothing colors exactly as in their reference image, but give them the new pose, expression and setting described here." + (comRef.length > 1 ? " They are different people: do not mix their faces or clothes." : "") : "";
  return `${ESTILOS[l.estilo][1]}. Scene: ${(c.cena || c.descricao).replace(/[^.!?]$/, "$&.")} ${l.local ? `Setting of the story, unless the scene says it happens somewhere else: ${l.local} ` : ""}${quem ? "Characters: " + quem : ""}${fiel} ${ps.length > 1 ? "Differences in height are only differences in body height between adults of normal proportions, unless a character is described as a child. " : ""}${correcao ? "Important correction: " + correcao + " " : ""}${c === l.capa ? "Striking cover composition with calm empty space at the top. " : ""}${SEM_TEXTO}${TEM_PAPEL.test(c.cena || c.descricao) ? " " + SEM_ESCRITA : ""}`.replace(/\s+/g, " ").trim();
}
const coisa = p => /\b(robot|machine|kiosk|device)\b/i.test(p.visual);
/** O retrato parte sempre da imagem original, para as repetições não se afastarem dela. */
async function desenharRetrato(l, p, modelo = NORMAL) {
  let atual = await Dados.imagem("o" + p.id);
  if (!atual && !p.criado) { atual = await Dados.imagem("p" + p.id); if (atual) await Dados.porImagem("o" + p.id, atual); }
  const base = ESTILOS[l.estilo][1].replace(", detailed background", "");
  const im = await cloudflare(modelo, coisa(p) ? `${base}. Design reference of one object, ${p.visual}. ${atual ? "Same object as in reference image 0, with exactly the same design and colors. " : ""}Full object, front view, centered, plain light grey background, even light, no people. ${SEM_TEXTO}` : `${base}. Character reference portrait of one person, ${p.visual}.${idade(p)} ${atual ? "Same person as in reference image 0: keep the face, hairstyle, age, body type and clothes exactly the same. " : ""}Shown from the waist up, facing the viewer, relaxed neutral expression, arms down, empty hands, plain light grey background, even light, no effects. ${SEM_TEXTO}`, 1024, 1024, atual ? [atual] : []);
  await Dados.porImagem("p" + p.id, im); p.neutro = true; p.criado = !atual; if (p.elenco && !l.soElenco) { const f = (await Dados.elenco()).find(q => q.id === p.id); if (f) await Dados.porElenco({ ...f, neutro: true, criado: p.criado }); } await Dados.guardar(l);
  return im;
}
/** Nos retratos neutros a cara está sempre no mesmo sítio: recorta-a para dar ao modelo mais pormenor. */
async function recorteCara(blob) {
  const m = await abrirImagem(blob), c = document.createElement("canvas"), L = Math.round(m.naturalWidth * 0.52); c.width = c.height = 500;
  c.getContext("2d").drawImage(m, (m.naturalWidth - L) / 2, m.naturalHeight * 0.02, L, L, 0, 0, 500, 500);
  return new Promise(r => c.toBlob(r, "image/jpeg", 0.93));
}
async function desenharCena(l, c, modelo = NORMAL, aviso = () => { }) {
  await ligar(l); await garantirLocal(l);
  const ps = presentes(l, c), refs = [], caras = [], rec = [];
  for (const p of ps) refs.push(await Dados.imagem("p" + p.id) || await desenharRetrato(l, p));
  for (const [i, p] of ps.entries()) if (ps.length <= 2 && p.neutro && !coisa(p)) { rec.push(await recorteCara(refs[i])); caras.push(p.id); }
  const [w, h] = FORMATOS[c.formato], fazer = corr => cloudflare(modelo, promptCena(l, c, ps.map(p => p.id), caras, corr), w, h, [...refs, ...rec]);
  const guardar = async im => { const ant = await Dados.imagem(c.id); if (ant) await Dados.porImagem(c.id + "_ant", ant); await Dados.porImagem(c.id, im); };
  const ver = async im => { try { return await verificar(l, c, ps, refs, im); } catch { return null; } }; // sem quota do Gemini, o desenho fica como está
  let im = await fazer(""), v = null; c.alerta = "";
  if (l.verificar !== false) {
    aviso("A verificar o desenho…"); v = await ver(im);
    if (v && !v.ok) { await guardar(im); aviso("A corrigir o desenho…"); im = await fazer(v.correcao || v.problema); v = await ver(im); if (v && !v.ok) c.alerta = v.problema; }
  }
  await guardar(im); await Dados.guardar(l);
}
async function reverCena(l, c) {
  const im = await Dados.imagem(c.id), ps = presentes(l, c), refs = []; if (!im) return;
  for (const p of ps) { const r = await Dados.imagem("p" + p.id); if (!r) return; refs.push(r); }
  const v = await verificar(l, c, ps, refs, im); c.alerta = v.ok ? "" : v.problema;
}

// ---------- montagem da tira ----------
const LARG = 1080, ESPACO = { curta: 50, normal: 130, longa: 340 };
function partirTexto(x, texto, max) {
  const ls = []; let a = "";
  for (const p of texto.split(/\s+/)) { const n = a ? a + " " + p : p; if (a && x.measureText(n).width > max) { ls.push(a); a = p; } else a = n; }
  return ls.concat(a || []);
}
function medirBalao(x, f) {
  const grito = f.tipo === "grito", narr = f.tipo === "narracao", tam = grito ? 62 : 43, passo = tam * 1.16;
  x.font = grito ? `${tam}px Bangers` : `700 ${tam}px Comica`;
  const texto = grito ? f.texto.toUpperCase() : f.texto, area = x.measureText(texto).width * passo;
  const ls = partirTexto(x, texto, narr ? 780 : Math.min(600, Math.max(250, Math.sqrt(area * 2.6)))), tw = Math.max(...ls.map(l => x.measureText(l).width)), th = ls.length * passo;
  const w = narr ? tw + 64 : grito ? tw * 1.3 + 110 : tw * 1.24 + 76, h = narr ? th + 44 : grito ? th * 1.4 + 100 : th * 1.34 + 62;
  return { f, ls, tam, passo, w, h, fonte: x.font };
}
function pintarBalao(x, b, alvo) {
  const cx = b.x + b.w / 2, cy = b.y + b.h / 2, a = Math.atan2(alvo[1] - cy, alvo[0] - cx), tipo = b.f.tipo;
  const borda = (g, r = 1) => [cx + Math.cos(g) * b.w / 2 * r, cy + Math.sin(g) * b.h / 2 * r], p = new Path2D();
  if (tipo === "narracao") p.rect(b.x, b.y, b.w, b.h);
  else if (tipo === "grito") { const n = 30; for (let i = 0; i <= n; i++) p.lineTo(...borda(2 * Math.PI * i / n, i % 2 ? 0.84 : 1)); p.closePath(); }
  else p.ellipse(cx, cy, b.w / 2, b.h / 2, 0, 0, 7);
  const extra = [];
  if (tipo === "fala") { const q = new Path2D(), e = borda(a); q.moveTo(...borda(a - 0.17, 0.95)); q.lineTo(e[0] + Math.cos(a) * 54, e[1] + Math.sin(a) * 54); q.lineTo(...borda(a + 0.17, 0.95)); q.closePath(); extra.push(q); }
  if (tipo === "pensamento") { const e = borda(a); for (const [d, r] of [[20, 13], [46, 8]]) { const q = new Path2D(); q.arc(e[0] + Math.cos(a) * d, e[1] + Math.sin(a) * d, r, 0, 7); extra.push(q); } }
  x.lineJoin = "round"; x.strokeStyle = "#111"; x.lineWidth = 9;
  for (const q of [p, ...extra]) x.stroke(q);
  x.fillStyle = tipo === "narracao" ? "#fffbe9" : "#fff";
  for (const q of [p, ...extra]) x.fill(q);
  x.fillStyle = "#111"; x.font = b.fonte; x.textAlign = "center"; x.textBaseline = "middle";
  b.ls.forEach((l, i) => x.fillText(l, cx, cy + (i - (b.ls.length - 1) / 2) * b.passo + b.tam * 0.04));
}
async function abrirImagem(blob) { const u = URL.createObjectURL(blob), m = new Image(); m.src = u; try { await m.decode(); return m; } finally { setTimeout(() => URL.revokeObjectURL(u), 1000); } }
const fontes = () => Promise.all([document.fonts.load("700 40px Comica", "ãç"), document.fonts.load("40px Bangers", "ÃÇ")]);

/** Desenha uma vinheta com os balões a entrar nos espaços. i = -1 é a capa. */
async function bloco(l, i) {
  await fontes();
  const capa = i < 0, c = capa ? l.capa : l.cenas[i], blob = await Dados.imagem(c.id), m = blob && await abrirImagem(blob);
  const [fw, fh] = FORMATOS[c.formato], rw = m ? m.naturalWidth : fw, rh = m ? m.naturalHeight : fh;
  const cv = document.createElement("canvas"), x = cv.getContext("2d"), mg = capa || c.formato !== "quadrado" ? 0 : 36, pw = LARG - 2 * mg, ph = Math.round(pw * rh / rw);
  const bs = c.falas.filter(f => f.texto.trim()).map(f => medirBalao(x, f)), n = bs.filter(b => b.f.lugar === "auto").length; let k = 0;
  const cima = [], baixo = [];
  for (const b of bs) (b.f.lugar === "cima" || b.f.lugar === "auto" && k++ < Math.ceil(n / 2) ? cima : baixo).push(b);
  const lado = (b, j) => { b.x = b.f.tipo === "narracao" ? 30 : j % 2 ? LARG - b.w - 34 : 34; };
  let y = cima.length ? 14 : 0;
  cima.forEach((b, j) => { lado(b, j + i); b.y = y; y += b.h + 14; });
  const ult = cima.at(-1), py = ult ? Math.round(ult.y + ult.h - Math.min(110, ult.h * 0.5)) : 0;
  y = py + ph; if (baixo[0]) y -= Math.min(110, baixo[0].h * 0.5);
  baixo.forEach((b, j) => { lado(b, j + i + cima.length); b.y = y; y += b.h + 14; });
  const fim = Math.max(py + ph, y), ultimo = i === l.cenas.length - 1;
  cv.width = LARG; cv.height = Math.round(fim + (capa ? 90 : ultimo ? 330 : ESPACO[c.pausa]));
  const claro = l.fundo === "branco"; x.fillStyle = claro ? "#fff" : "#101012"; x.fillRect(0, 0, cv.width, cv.height);
  if (m) { x.imageSmoothingQuality = "high"; x.drawImage(m, mg, py, pw, ph); }
  else { x.fillStyle = "#dcdcd6"; x.fillRect(mg, py, pw, ph); x.fillStyle = "#55554f"; x.font = "700 38px Comica"; x.textAlign = "center"; x.textBaseline = "middle"; partirTexto(x, c.descricao || "Por desenhar", 760).slice(0, 7).forEach((q, j, a) => x.fillText(q, LARG / 2, py + ph / 2 + (j - a.length / 2) * 50)); }
  if (!capa) { x.strokeStyle = claro ? "#161616" : "#000"; x.lineWidth = 6; if (mg) x.strokeRect(mg, py, pw, ph); else { x.fillStyle = x.strokeStyle; x.fillRect(0, py, LARG, 6); x.fillRect(0, py + ph - 6, LARG, 6); } }
  for (const b of [...cima, ...baixo]) pintarBalao(x, b, [LARG / 2 + (b.x + b.w / 2 - LARG / 2) * 0.35, py + ph / 2]);
  if (capa) {
    let tam = 190, ls; do { tam -= 8; x.font = tam + "px Bangers"; ls = partirTexto(x, l.titulo.toUpperCase(), LARG - 120); } while (tam > 70 && (ls.length > 3 || ls.some(q => x.measureText(q).width > LARG - 100)));
    x.textAlign = "center"; x.textBaseline = "top"; x.lineJoin = "round"; x.strokeStyle = "#111"; x.lineWidth = tam * 0.2; x.fillStyle = "#fff";
    ls.forEach((q, j) => { x.strokeText(q, LARG / 2, 70 + j * tam * 1.04); x.fillText(q, LARG / 2, 70 + j * tam * 1.04); });
    if (l.autor) { x.font = "700 52px Comica"; x.textBaseline = "bottom"; x.lineWidth = 12; x.strokeText(l.autor, LARG / 2, ph - 50); x.fillText(l.autor, LARG / 2, ph - 50); }
  }
  if (ultimo) { x.font = "110px Bangers"; x.textAlign = "center"; x.textBaseline = "middle"; x.fillStyle = claro ? "#161616" : "#fff"; x.fillText("FIM", LARG / 2, fim + 185); }
  return new Promise(r => cv.toBlob(b => r({ blob: b, w: cv.width, h: cv.height }), "image/jpeg", 0.9));
}

// ---------- exportar ----------
const utf8 = s => new TextEncoder().encode(s);
async function criarPdf(l, aviso) {
  const partes = [], pos = []; let tam = 0;
  const por = p => { if (typeof p === "string") p = utf8(p); partes.push(p); tam += p.size ?? p.length; };
  const obj = (n, f) => { pos[n] = tam; por(n + " 0 obj\n"); f(); por("\nendobj\n"); };
  por("%PDF-1.4\n"); const N = l.cenas.length + 1, E = 0.5;
  for (let i = 0; i < N; i++) {
    aviso(i, N); const b = await bloco(l, i - 1), k = 4 + i * 3, W = b.w * E, H = b.h * E, d = `q ${W} 0 0 ${H} 0 0 cm /I Do Q`;
    obj(k, () => por(`<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${W} ${H}]/Resources<</XObject<</I ${k + 2} 0 R>>>>/Contents ${k + 1} 0 R>>`));
    obj(k + 1, () => por(`<</Length ${d.length}>>stream\n${d}\nendstream`));
    obj(k + 2, () => { por(`<</Type/XObject/Subtype/Image/Width ${b.w}/Height ${b.h}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${b.blob.size}>>stream\n`); por(b.blob); por("\nendstream"); });
  }
  const hex = s => "<FEFF" + Array.from({ length: s.length }, (_, i) => s.charCodeAt(i).toString(16).padStart(4, "0")).join("") + ">";
  obj(1, () => por("<</Type/Catalog/Pages 2 0 R/PageLayout/OneColumn>>"));
  obj(2, () => por(`<</Type/Pages/Count ${N}/Kids[${Array.from({ length: N }, (_, i) => 4 + i * 3 + " 0 R").join(" ")}]>>`));
  obj(3, () => por(`<</Title${hex(l.titulo)}/Author${hex(l.autor)}>>`));
  const xr = tam; por(`xref\n0 ${pos.length}\n0000000000 65535 f \n` + pos.slice(1).map(p => String(p).padStart(10, "0") + " 00000 n \n").join("") + `trailer<</Size ${pos.length}/Root 1 0 R/Info 3 0 R>>\nstartxref\n${xr}\n%%EOF`);
  return new Blob(partes, { type: "application/pdf" });
}
const TAB = Uint32Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xEDB88320 ^ n >>> 1 : n >>> 1; return n; });
const crc = a => { let c = -1; for (const b of a) c = TAB[(c ^ b) & 255] ^ c >>> 8; return ~c >>> 0; };
async function criarZip(l, aviso) {
  const partes = [], dir = []; let tam = 0; const N = l.cenas.length + 1;
  const reg = (v, campos) => { const b = new DataView(new ArrayBuffer(campos.reduce((a, c) => a + c[0], 0))); let p = 0; for (const [n, x] of campos) { n === 2 ? b.setUint16(p, x, true) : b.setUint32(p, x, true); p += n; } return new Uint8Array(b.buffer); };
  for (let i = 0; i < N; i++) {
    aviso(i, N); const a = new Uint8Array(await (await bloco(l, i - 1)).blob.arrayBuffer()), nome = utf8(String(i).padStart(3, "0") + ".jpg"), c = crc(a);
    const com = [[2, 20], [2, 0], [2, 0], [2, 0], [2, 0x21], [4, c], [4, a.length], [4, a.length], [2, nome.length], [2, 0]];
    dir.push(reg(0, [[4, 0x02014b50], [2, 20], ...com, [2, 0], [2, 0], [2, 0], [4, 0], [4, tam]]), nome);
    const h = reg(0, [[4, 0x04034b50], ...com]); partes.push(h, nome, new Blob([a])); tam += h.length + nome.length + a.length;
  }
  const td = dir.reduce((s, d) => s + d.length, 0);
  return new Blob([...partes, ...dir, reg(0, [[4, 0x06054b50], [2, 0], [2, 0], [2, N], [2, N], [4, td], [4, tam], [2, 0]])], { type: "application/zip" });
}
async function criarCopia(l) {
  const imagens = {};
  for (const k of [...cenasDe(l).map(c => c.id), ...l.personagens.flatMap(p => ["p" + p.id, "o" + p.id])]) { const b = await Dados.imagem(k); if (b) imagens[k] = await b64(b); }
  return new Blob([JSON.stringify({ mangastudio: 1, livro: l, imagens })], { type: "application/json" });
}
async function importarElenco(d) {
  const ja = new Set((await Dados.elenco()).map(p => chaveNome(p.nome))); let n = 0, saltadas = 0, ordem = Date.now();
  for (const q of d.elenco.slice(0, 40)) {
    const p = limparLivro({ personagens: [q] }).personagens[0], ims = d.imagens || {}; if (!p.nome) continue;
    if (ja.has(chaveNome(p.nome))) { saltadas++; continue; }
    const velho = q.id; p.id = novoId(); p.ordem = ordem++;
    for (const pre of ["p", "o"]) if (ims[pre + velho]) await Dados.porImagem(pre + p.id, await comoJpeg(deB64(ims[pre + velho], "image/jpeg"), 1600));
    await Dados.porElenco(p); n++;
  }
  return { elenco: true, n, saltadas };
}
async function copiaElenco() {
  const elenco = await Dados.elenco(), imagens = {};
  for (const p of elenco) for (const pre of ["p", "o"]) { const b = await Dados.imagem(pre + p.id); if (b) imagens[pre + p.id] = await b64(b); }
  return new Blob([JSON.stringify({ mangastudio: 1, elenco, imagens })], { type: "application/json" });
}
async function importar(ficheiro) {
  let d; try { d = JSON.parse(await ficheiro.text()); } catch { }
  if (d && d.mangastudio && d.elenco) return importarElenco(d);
  if (!d || !d.mangastudio || !d.livro) throw new Erro("Esse ficheiro não é um livro do MangaStudio.");
  const l = limparLivro(d.livro), troca = {}; // ids novos, para nunca escrever por cima de um livro que já cá esteja
  const novo = i => troca[i] = novoId();
  const pares = [...cenasDe(l).map(c => [c, ""]), ...l.personagens.map(p => [p, "p"])]; l.id = novoId();
  for (const [o, pre] of pares) { const k = pre + o.id, im = (d.imagens || {})[k]; const org = pre && (d.imagens || {})["o" + o.id]; o.id = novo(k); if (pre) o.elenco = false; if (im) await Dados.porImagem(pre + o.id, await comoJpeg(deB64(im, "image/jpeg"), 1600)); if (org) await Dados.porImagem("o" + o.id, await comoJpeg(deB64(org, "image/jpeg"), 1600)); }
  await Dados.guardar(l); return l;
}
async function entregar(blob, nome, tipo, partilhar) {
  const id = novoId(), P = 768 * 1024;
  for (let i = 0; i < blob.size; i += P) { const e = Native.append(id, await b64(blob.slice(i, i + P)), i === 0); if (e) throw new Erro("Não foi possível gravar: " + e); }
  try { await nativo(r => Native.finish(r, id, nome, tipo, partilhar)); } catch { throw new Erro("Não foi possível gravar o ficheiro. Confirme se há espaço livre."); }
}
