/* Motor da Cantiga: fala com o ACE-Step (Hugging Face), com o Gemini e com o MusicBrainz. */
'use strict';

// Servidores gratuitos com o motor ACE-Step, por ordem de preferência.
// full: API completa; jam: frase ou letra, devolve WAV; v1: versão anterior do motor, precisa de letra.
const SERVERS = [
  { kind: 'full', url: 'https://blursed-ace-step-v1-5.hf.space' },
  { kind: 'jam', url: 'https://victor-ace-step-jam.hf.space', max: 120 },
  { kind: 'v1', url: 'https://ace-music-ace-step.hf.space', max: 240 },
  { kind: 'full', url: 'https://ace-music-ace-step-v1-5.hf.space' },
];
const STALL_MS = 240000;
const GEMINI = 'https://generativelanguage.googleapis.com/v1beta/models/';
const GEMINI_MODELS = ['gemini-flash-latest', 'gemini-3.8-flash', 'gemini-3.5-flash-lite', 'gemini-2.5-flash-lite'];

class AppError extends Error {}

/* ---------- Ponte com o Android ---------- */
const pending = new Map();
let seq = 0;

window.onNative = (id, type, data) => {
  if (id === 'player') return window.onPlayer && window.onPlayer(type, data);
  const p = pending.get(id);
  if (!p) return;
  if (type === 'line') return p.onLine && p.onLine(data);
  pending.delete(id);
  if (type === 'error') p.reject(Object.assign(new AppError('A ligação caiu (' + String(data).slice(0, 90) + ').'), { net: true }));
  else p.resolve(data);
};

function nativeCall(start, onLine) {
  const id = 'r' + (++seq);
  const promise = new Promise((resolve, reject) => pending.set(id, { resolve, reject, onLine }));
  start(id);
  return { id, promise };
}

const job = { cancelled: false, id: null };
function cancelJob() {
  job.cancelled = true;
  if (job.id) {
    const p = pending.get(job.id);
    pending.delete(job.id);
    Native.cancel(job.id);
    if (p) p.reject(new AppError('cancelado'));
  }
}

async function request(method, url, { headers = {}, body, onLine, stall } = {}) {
  if (job.cancelled) throw new AppError('cancelado');
  const h = { ...headers };
  if (body !== undefined) h['Content-Type'] = 'application/json';
  const c = nativeCall(id => Native.http(id, method, url, JSON.stringify(h),
    body === undefined ? '' : JSON.stringify(body), !!onLine), onLine);
  job.id = c.id;
  // Se o servidor deixar de dar sinal, desiste deste pedido.
  let watch = null;
  if (stall) {
    stall.last = Date.now();
    watch = setInterval(() => {
      const p = pending.get(c.id);
      if (!p || Date.now() - stall.last < STALL_MS) return;
      pending.delete(c.id); Native.cancel(c.id); p.reject(new AppError('O servidor demorou demasiado tempo.'));
    }, 5000);
  }
  try { return await c.promise; } finally { job.id = null; clearInterval(watch); }
}

/* ---------- ACE-Step via Gradio ---------- */
// O Hugging Face lê este cabeçalho e retira-o: o dono do servidor não vê a chave.
const hfHeaders = token => ({ 'X-HF-Authorization': 'Bearer ' + token });
const schemas = new Map();

async function loadSchema(base, token) {
  if (schemas.has(base)) return schemas.get(base);
  const get = async path => {
    const r = await request('GET', base + path, { headers: hfHeaders(token) });
    if (r.status === 401 || r.status === 403) throw Object.assign(new AppError('A chave do Hugging Face não foi aceite. Confirma-a nas Definições.'), { auth: r.status === 401 });
    if (r.status !== 200) throw new AppError('O servidor de música está em baixo ou a arrancar. Tenta daqui a uns minutos.');
    try { return JSON.parse(r.body); } catch (e) { throw new AppError('O servidor de música respondeu de forma inesperada. Tenta mais tarde.'); }
  };
  const info = await get('/gradio_api/info');
  const config = await get('/config');
  const schema = { info, config };
  schemas.set(base, schema);
  return schema;
}

const cleanName = n => String(n || '').replace(/^\//, '');

function endpoint(s, name) {
  const api = s.info.named_endpoints && s.info.named_endpoints['/' + name];
  const deps = s.config.dependencies || [];
  const at = deps.findIndex(d => cleanName(d.api_name) === name);
  if (!api || at < 0) throw new AppError('O servidor de música mudou e a app precisa de ser atualizada.');
  const types = new Map((s.config.components || []).map(c => [c.id, c.type]));
  const dep = deps[at];
  return { api, dep, fn: dep.id === undefined ? at : dep.id, isState: id => types.get(id) === 'state' };
}

/** Junta os valores pedidos aos valores por omissão, pela ordem que o servidor espera. */
function buildData(ep, values) {
  const params = ep.api.parameters;
  const args = params.map(p => {
    for (const k of [p.label, p.parameter_name]) if (k && Object.prototype.hasOwnProperty.call(values, k)) return values[k];
    if (p.parameter_has_default) return p.parameter_default;
    return p.component === 'Textbox' ? '' : null;
  });
  const missing = Object.keys(values).filter(k => !params.some(p => p.label === k || p.parameter_name === k));
  if (missing.some(k => /^(prompt|lyrics|description)$/i.test(k))) throw new AppError('O servidor de música mudou e a app precisa de ser atualizada.');
  // Os componentes "state" não vêm em /info mas contam na lista de entradas.
  const ids = ep.dep.inputs || [];
  if (ids.filter(id => !ep.isState(id)).length !== args.length) return args;
  let i = 0;
  return ids.map(id => ep.isState(id) ? null : args[i++]);
}

const unwrap = v => v && typeof v === 'object' && v.__type__ === 'update' ? v.value : v;

function readOutput(ep, data) {
  const ids = ep.dep.outputs || [];
  const values = ids.length === data.length ? data.filter((_, i) => !ep.isState(ids[i])) : data;
  const out = {};
  ep.api.returns.forEach((r, i) => { if (!(r.label in out)) out[r.label] = unwrap(values[i]); });
  return out;
}

/** Procura ficheiros de áudio em qualquer parte da resposta. */
function findAudio(base, node, found = []) {
  if (typeof node === 'string') {
    // Áudio que veio dentro da resposta e que o Android já guardou.
    const m = node.match(/saved:([\w-]+\.wav)/);
    if (m && !found.includes(m[0])) found.push(m[0]);
    return found;
  }
  if (!node || typeof node !== 'object') return found;
  if (typeof node.path === 'string' && /\.(mp3|flac|wav)$/i.test(node.path)) {
    const url = base + '/gradio_api/file=' + encodeURI(node.path).replace(/#/g, '%23').replace(/\?/g, '%3F');
    if (!found.includes(url)) found.push(url);
    return found;
  }
  for (const v of Object.values(node)) findAudio(base, v, found);
  return found;
}

function explain(raw) {
  const t = String(raw || '').replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
  if (/not fully initialized|not initialized/i.test(t)) return 'O servidor está ligado mas sem o motor de música carregado.';
  if (/quota|exceeded|unlogged|daily/i.test(t)) {
    const wait = t.match(/try again in (\d+:\d+:\d+)/i);
    return 'Gastaste o limite gratuito de hoje no Hugging Face.' + (wait ? ' Podes voltar a criar daqui a ' + wait[1] + ' (h:m:s).' : ' Renova-se 24 horas depois da primeira música.');
  }
  if (/no gpu|gpu task aborted|timeout|busy/i.test(t)) return 'Os servidores gratuitos estão cheios. Tenta daqui a uns minutos.';
  return 'O servidor não conseguiu criar a música.' + (t ? ' Detalhe: ' + t.slice(0, 160) : ' Tenta de novo.');
}

async function callSpace(base, token, name, values, onStatus) {
  const ep = endpoint(await loadSchema(base, token), name);
  const stall = { last: Date.now() };
  const session = (crypto.randomUUID ? crypto.randomUUID() : 's' + Date.now() + Math.random().toString(36).slice(2));
  const headers = hfHeaders(token);
  const join = await request('POST', base + '/gradio_api/queue/join', {
    headers, body: { data: buildData(ep, values), fn_index: ep.fn, session_hash: session, event_data: null, trigger_id: null },
  });
  if (join.status !== 200) { schemas.delete(base); throw new AppError(explain(join.body)); }
  let final = null, error = null;
  const audio = [];
  await request('GET', base + '/gradio_api/queue/data?session_hash=' + session, {
    headers: { ...headers, Accept: 'text/event-stream' }, stall,
    onLine: line => {
      if (!line.startsWith('data:')) return;
      let m; try { m = JSON.parse(line.slice(5)); } catch (e) { return; }
      if (m.msg !== 'heartbeat') stall.last = Date.now();
      if (m.msg === 'estimation' && m.rank > 0) onStatus('Na fila: ' + m.rank + ' à tua frente');
      else if (m.msg === 'process_starts') onStatus(null);
      else if (m.msg === 'progress') {
        const p = (m.progress_data || [])[0];
        if (p && typeof p.progress === 'number') onStatus(null, p.progress);
      } else if (m.msg === 'process_generating') findAudio(base, m.output && m.output.data, audio);
      else if (m.msg === 'process_completed') {
        if (m.success === false) error = (m.output && m.output.error) || 'erro';
        else final = (m.output && m.output.data) || [];
      } else if (m.msg === 'unexpected_error') error = m.message || 'erro';
    },
  });
  if (error !== null) throw new AppError(explain(error === 'erro' ? '' : error));
  if (!final) throw new AppError('A ligação ao servidor caiu a meio. Tenta de novo.');
  return { out: readOutput(ep, final), raw: final, audio: findAudio(base, final, audio) };
}

/* ---------- Estilo de um intérprete ---------- */
async function artistFromMusicBrainz(name) {
  const q = encodeURIComponent('artist:"' + name.replace(/["\\]/g, '') + '"');
  const r = await request('GET', 'https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=' + q, { headers: { Accept: 'application/json' } });
  if (r.status !== 200) return null;
  let list = []; try { list = JSON.parse(r.body).artists || []; } catch (e) { return null; }
  const a = list.find(x => x.score >= 85 && (x.tags || []).length);
  if (!a) return null;
  const tags = a.tags.filter(t => t.count > 0 && !/^\d|seen|favou?rite|artist|singer/i.test(t.name) && t.name.toLowerCase() !== a.name.toLowerCase())
    .sort((x, y) => y.count - x.count).slice(0, 6).map(t => t.name);
  if (!tags.length) return null;
  const voice = a.gender === 'female' ? 'female vocal' : a.gender === 'male' ? 'male vocal' : '';
  return { style: tags.join(', '), voice };
}

/* ---------- Gemini (opcional) ---------- */
const GEMINI_RULES = `You prepare input for a music generation model. Answer only with JSON: {"title": string, "caption": string, "lyrics": string}.
caption: one paragraph in English, 40-80 words, describing genre, era, instruments, tempo, mood, vocal type and production. If a reference performer is given, translate their general style into musical terms and never write any performer's name.
lyrics: singable, with section tags on their own line, only from [Intro], [Verse], [Pre-Chorus], [Chorus], [Bridge], [Outro].
Lyrics you write must be fully original: never quote or paraphrase existing songs. "Português (Portugal)" means European Portuguese spelling and vocabulary, never Brazilian.
title: short, in the language of the lyrics.`;

const pause = ms => new Promise(r => setTimeout(r, ms));

/** Repete quando a rede falha. */
async function retryNet(times, fn) {
  for (let i = 1; ; i++) {
    try { return await fn(); } catch (e) {
      if (job.cancelled || !e.net || i >= times) throw e;
      await pause(i * 2000);
    }
  }
}

async function askGemini(key, prompt) {
  let last = 0;
  for (const model of GEMINI_MODELS) {
    let r;
    try { r = await retryNet(2, () => request('POST', GEMINI + model + ':generateContent', {
      headers: { 'x-goog-api-key': key },
      body: {
        systemInstruction: { parts: [{ text: GEMINI_RULES }] },
        contents: [{ role: 'user', parts: [{ text: prompt }] }],
        generationConfig: { temperature: 1, responseMimeType: 'application/json' },
      },
    })); } catch (e) {
      if (job.cancelled) throw e;
      return { failed: 'rede' }; // segue sem o Gemini
    }
    last = r.status;
    if (r.status === 401 || r.status === 403 || (r.status === 400 && /api key/i.test(r.body)))
      throw new AppError('A chave do Gemini não foi aceite. Corrige-a ou apaga-a nas Definições.');
    if (r.status !== 200) continue;
    try {
      const parts = JSON.parse(r.body).candidates[0].content.parts;
      const o = JSON.parse(parts.filter(p => !p.thought).map(p => p.text || '').join(''));
      if (o && typeof o.caption === 'string' && o.caption) return o;
    } catch (e) { /* tenta o modelo seguinte */ }
  }
  return { failed: last };
}

/* ---------- Criar a música ---------- */
const TAGS = [
  [/^(intro(du[cç][aã]o)?)$/i, 'Intro'], [/^(verso|estrofe|quadra)\s*\d*$/i, 'Verse'],
  [/^pr[eé][- ]?refr[aã]o$/i, 'Pre-Chorus'], [/^refr[aã]o(\s*(final|\d+))?$/i, 'Chorus'],
  [/^ponte$/i, 'Bridge'], [/^(final|fim|outro)$/i, 'Outro'], [/^solo$/i, 'Solo'],
];
function normalizeLyrics(text) {
  let t = text.replace(/\r/g, '').trim().replace(/^t[ií]tulo:.*\n+/i, '');
  t = t.replace(/^[ \t]*[\[(]([^\])\n]{2,24})[\])][ \t]*$/gm, (all, tag) => {
    const hit = TAGS.find(([re]) => re.test(tag.trim()));
    return hit ? '[' + hit[1] + ']' : all.trim();
  });
  // Sem marcadores, cada estrofe passa a verso; a que se repete é o refrão.
  if (!/^\[[^\]]+\]$/m.test(t)) {
    const blocks = t.split(/\n\s*\n/).map(b => b.trim()).filter(Boolean);
    t = blocks.map(b => (blocks.filter(x => x === b).length > 1 ? '[Chorus]\n' : '[Verse]\n') + b).join('\n\n');
  }
  return t;
}

/** Guarda o áudio no telemóvel. A música já está feita, por isso insiste antes de desistir. */
async function download(audio, token, onStep) {
  onStep('A guardar no telemóvel');
  const pick = audio.find(u => /\.mp3$/i.test(u)) || audio[0];
  if (pick.startsWith('saved:')) return pick.slice(6);
  const file = 'c' + Date.now().toString(36) + pick.match(/\.(mp3|flac|wav)$/i)[0].toLowerCase();
  try {
    await retryNet(5, () => {
      if (job.cancelled) throw new AppError('cancelado');
      return nativeCall(i => Native.fetchSong(i, pick, JSON.stringify(hfHeaders(token)), file)).promise;
    });
  } catch (e) {
    if (job.cancelled) throw e;
    throw new AppError('A música foi feita, mas não foi possível descarregá-la. ' + e.message);
  }
  if (job.cancelled) { Native.remove(file); throw new AppError('cancelado'); }
  return file;
}

/** Faz a música num servidor. Devolve { file, lyrics, title }. A letra feita fica em song para o servidor seguinte. */
async function makeOn(server, req, token, song, onStep) {
  const base = server.url, seconds = Math.min(req.seconds, server.max || req.seconds);
  const write = (msg, p) => onStep(msg || 'A escrever a letra', p), play = (msg, p) => onStep(msg || 'A compor e a gravar', p);
  let title = '', g;
  if (server.kind === 'jam' && !song.lyrics) {
    onStep('A escrever e a compor');
    g = await callSpace(base, token, 'create', {
      description: req.text + '. Style: ' + song.caption + '. Lyrics in ' + req.lang.en + '.', audio_duration: seconds, community: false,
    }, (msg, p) => onStep(msg || 'A escrever e a compor', p));
    try { const o = JSON.parse(g.raw[0]); song.lyrics = String(o.lyrics || ''); title = String(o.title || ''); } catch (e) { /* fica sem letra visível */ }
  } else {
    if (!song.lyrics) {
      if (server.kind !== 'full') throw new AppError('Este servidor precisa de uma letra.');
      onStep('A escrever a letra');
      const s = await callSpace(base, token, 'handle_create_sample_wrapper', {
        'Song Description': req.text + '. Style: ' + song.caption, 'Instrumental': false, 'Vocal Language (optional)': req.lang.code,
      }, write);
      const made = String(s.out.Lyrics || '').trim();
      if (!made) throw new AppError(explain(s.out['Generation Status']));
      song.lyrics = made;
    }
    onStep('A compor e a gravar');
    if (server.kind === 'full') g = await callSpace(base, token, 'generation_wrapper', {
      'Prompt': song.caption, 'Lyrics': song.lyrics, 'Vocal Language': req.instrumental ? 'unknown' : req.lang.code,
      'Audio Duration (seconds)': seconds, 'batch size': 1, 'Audio Format': 'mp3',
    }, play);
    else if (server.kind === 'jam') g = await callSpace(base, token, 'generate', { prompt: song.caption, lyrics: song.lyrics, audio_duration: seconds }, play);
    else g = await callSpace(base, token, '__call__', { prompt: song.caption, lyrics: song.lyrics.toLowerCase().replace(/\[pre-chorus\]/g, '[bridge]').replace('[instrumental]', '[inst]'), audio_duration: seconds, infer_step: 27 }, play);
  }
  if (!g.audio.length) throw new AppError(explain(g.out['Generation Status']));
  return { file: await download(g.audio, token, onStep), lyrics: song.lyrics, title };
}

async function tryServers(req, token, song, onStep) {
  const errors = [];
  for (let i = 0; i < SERVERS.length; i++) {
    if (i) onStep('A experimentar outro servidor');
    try { return await makeOn(SERVERS[i], req, token, song, onStep); } catch (e) {
      if (job.cancelled || e.auth) throw e;
      if (!(e instanceof AppError)) console.error(e);
      errors.push(e instanceof AppError ? e.message : 'Resposta inesperada.');
    }
  }
  const quota = errors.find(m => m.startsWith('Gastaste'));
  if (quota) throw new AppError(quota);
  throw new AppError('Nenhum dos servidores gratuitos conseguiu criar a música agora. Tenta mais tarde ou usa “Criar no Gemini”.\n' + errors.map((m, i) => (i + 1) + '. ' + m).join('\n'));
}

/**
 * req: { mode:'frase'|'letra', text, styles:[{pt,en}], extra, artist, voice:{en}, instrumental, lang:{code,name,en}, seconds }
 * keys: { hf, gemini }
 */
async function createSong(req, keys, onStep) {
  job.cancelled = false;
  const styleEn = req.styles.map(s => s.en);
  let title = '', caption = '', lyrics = req.mode === 'letra' ? normalizeLyrics(req.text) : '';
  const notes = [];

  if (keys.gemini) {
    onStep(req.mode === 'frase' && !req.instrumental ? 'A escrever a letra' : 'A preparar o estilo');
    const g = await askGemini(keys.gemini, [
      req.mode === 'letra' ? 'The lyrics below are final. Return "lyrics" as an empty string.\n\nLyrics:\n' + req.text
        : 'Idea for the song: ' + req.text,
      'Style: ' + (req.styles.map(s => s.pt + ' (' + s.en + ')').join('; ') || 'choose what suits the idea'),
      req.extra && 'More about the sound: ' + req.extra,
      req.artist && 'Reference performer (general style only): ' + req.artist,
      req.instrumental ? 'Instrumental, no vocals. Return "lyrics" as an empty string.' : 'Vocals: ' + (req.voice.en || 'your choice'),
      !req.instrumental && 'Language: ' + req.lang.name,
      'Length: about ' + req.seconds + ' seconds',
    ].filter(Boolean).join('\n'));
    if (g.caption) {
      caption = g.caption; title = g.title || '';
      if (req.mode === 'frase' && !req.instrumental) lyrics = normalizeLyrics(String(g.lyrics || ''));
    } else notes.push('O Gemini não respondeu, por isso a letra e o estilo foram feitos sem ele.');
  }

  if (!caption) {
    const parts = [...styleEn];
    let voice = req.voice.en;
    if (req.artist) {
      onStep('A estudar o estilo de ' + req.artist);
      let a = null;
      try { a = await artistFromMusicBrainz(req.artist); } catch (e) { if (job.cancelled) throw e; }
      if (a) { parts.push(a.style); voice = voice || a.voice; }
      else notes.push('Não encontrei o estilo de “' + req.artist + '”. Descreve-o em “Mais sobre o som”.');
    }
    if (req.extra) parts.push(req.extra);
    if (req.instrumental) parts.push('instrumental, no vocals');
    else { if (voice) parts.push(voice); parts.push('sung in ' + req.lang.en); }
    caption = parts.join(', ');
  }

  if (req.instrumental) lyrics = '[Instrumental]';

  const made = await tryServers(req, keys.hf, { caption, lyrics, title }, onStep);
  lyrics = made.lyrics; title = title || made.title;

  const id = 'c' + Date.now().toString(36), file = made.file;

  if (!title) {
    const first = (req.mode === 'letra' ? req.text : req.text).split('\n').map(l => l.trim()).find(l => l && !/^[\[(]/.test(l)) || 'Sem título';
    title = first.length > 42 ? first.slice(0, 40).replace(/\s+\S*$/, '') + '…' : first;
  }
  return { id, file, title, caption, lyrics, styles: req.styles.map(s => s.pt), artist: req.artist, when: Date.now(), notes };
}

/** Pedido pronto a colar na app Gemini, que cria a música com a conta do utilizador. */
function geminiPrompt(req) {
  const l = ['Cria uma música' + (req.instrumental ? ' instrumental, sem voz' : ' cantada em ' + req.lang.name) + '.'];
  if (req.mode === 'letra') l.push('Usa exatamente esta letra:\n\n' + normalizeLyrics(req.text) + '\n');
  else l.push('Ideia: ' + req.text);
  if (req.styles.length) l.push('Estilo: ' + req.styles.map(s => s.pt).join(', ') + '.');
  if (req.artist) l.push('Inspira-te no estilo musical geral de ' + req.artist + ' (instrumentos, ritmo e ambiente), com voz e melodia originais.');
  if (req.extra) l.push('Som: ' + req.extra + '.');
  if (!req.instrumental && req.voice.pt) l.push('Voz: ' + req.voice.pt + '.');
  l.push('Duração: cerca de ' + req.seconds + ' segundos.');
  return l.join('\n');
}
