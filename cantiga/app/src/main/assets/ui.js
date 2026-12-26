'use strict';
const $ = id => document.getElementById(id);
const STYLES = [
  ['Fado','Portuguese fado, guitarra portuguesa, classical guitar, melancholic, intimate'],
  ['Pop português','modern Portuguese pop, warm production, catchy chorus'],
  ['Rock português','Portuguese rock, electric guitars, live drums, anthemic'],
  ['Pimba','Portuguese pimba, festive accordion, keyboard, upbeat dance party'],
  ['Popular / Folclore','Portuguese folk, accordion, cavaquinho, bass drum, festive'],
  ['Intervenção','Portuguese protest folk song, acoustic guitar, poetic, solemn'],
  ['Pop','modern pop, catchy hook, polished production'],
  ['Rock','rock, electric guitars, driving drums'],
  ['Balada','emotional ballad, piano, strings, slow tempo'],
  ['Hip-hop','hip-hop, boom bap drums, deep bass, rap vocals'],
  ['Eletrónica','electronic dance music, synths, four on the floor, build-ups and drops'],
  ['Acústico','acoustic singer-songwriter, fingerpicked guitar, intimate'],
  ['Cante alentejano','Alentejo polyphonic choral singing, a cappella male choir, slow, solemn'],
  ['Kizomba','kizomba, zouk rhythm, sensual, smooth synths'],['Kuduro','kuduro, fast Angolan electronic percussion, energetic'],
  ['Morna','Cape Verdean morna, acoustic guitar, cavaquinho, nostalgic'],
  ['Bossa nova','bossa nova, nylon guitar, soft percussion, relaxed'],['Samba','samba, pandeiro, cavaquinho, surdo, joyful'],
  ['MPB','Brazilian MPB, nylon guitar, sophisticated harmony'],['Sertanejo','sertanejo, acoustic guitar, accordion, romantic'],
  ['Forró','forró, accordion, zabumba, triangle, danceable'],
  ['Synth-pop anos 80','1980s synth-pop, analog synths, gated drums'],['Indie','indie rock, jangly guitars, dreamy'],
  ['Punk','punk rock, fast distorted guitars, energetic'],['Metal','heavy metal, distorted riffs, double kick drums, powerful'],
  ['Trap','trap, 808 bass, rolling hi-hats, dark'],['R&B','contemporary R&B, smooth, lush chords'],['Soul / Motown','classic soul, Motown, horns, tambourine, groovy bass'],
  ['Funk','funk, slap bass, tight horns, groove'],['Disco','disco, strings, octave bass, four on the floor'],
  ['House','house music, deep bass, piano chords'],['Techno','techno, hypnotic, driving kick'],['Lo-fi','lo-fi hip-hop, dusty drums, mellow keys'],
  ['Jazz','jazz, upright bass, brushed drums, piano, saxophone'],['Swing','big band swing, brass section, upbeat'],['Blues','blues, electric guitar, shuffle, soulful'],
  ['Country','country, acoustic guitar, pedal steel, fiddle'],['Reggae','reggae, offbeat guitar, deep bass, laid-back'],
  ['Reggaeton','reggaeton, dembow rhythm, latin urban'],['Salsa','salsa, brass, piano montuno, congas'],['Flamenco','flamenco, spanish guitar, palmas, passionate'],
  ['Gospel','gospel, choir, hammond organ, uplifting'],['Orquestral','cinematic orchestral, strings, brass, epic'],
  ['Infantil','cheerful children\'s song, simple melody, glockenspiel, playful'],['Natal','Christmas song, sleigh bells, warm choir, cosy'],
].map(([pt, en]) => ({ pt, en }));
const VOICES = [['', '', 'À escolha da app'], ['female vocal', 'feminina', 'Feminina'], ['male vocal', 'masculina', 'Masculina'],
  ['male and female duet', 'dueto', 'Dueto'], ['choir vocals', 'coro', 'Coro'], ['none', '', 'Sem voz']];
const LANGS = [['pt', 'Português (Portugal)', 'European Portuguese, Lisbon accent'], ['pt', 'Português (Brasil)', 'Brazilian Portuguese'],
  ['en', 'Inglês', 'English'], ['es', 'Espanhol', 'Spanish'], ['fr', 'Francês', 'French'], ['it', 'Italiano', 'Italian'], ['de', 'Alemão', 'German']];

const load = (k, d) => { try { return JSON.parse(Native.get(k)) || d; } catch (e) { return d; } };
let songs = load('songs', []);
const form = Object.assign({ mode: 'frase', frase: '', letra: '', styles: [], artist: '', extra: '', voice: 0, lang: 0, secs: '120' }, load('form', {}));
let page = 'criar', open = null, all = false, state = { file: '', on: false }, dragging = false, timer = null;

const el = (tag, props = {}, ...kids) => { const n = Object.assign(document.createElement(tag), props); n.append(...kids); return n; };
const ICON = { play: 'M8 5l11 7-11 7z', pause: 'M8 5v14M16 5v14' };
const icon = d => { const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.innerHTML = '<path d="' + d + '"/>'; return s; };

/** Capa: painel de azulejo, diferente para cada música. */
function tile(seed) {
  let h = 2166136261; for (const c of seed) h = Math.imul(h ^ c.charCodeAt(0), 16777619);
  const rnd = () => { h = Math.imul(h ^ (h >>> 15), 2246822507); h ^= h >>> 13; return (h >>> 0) / 4294967296; };
  const inks = ['#17346b', '#2a5ca8', '#1d6f78', '#7a2e3a', '#355e3b'];
  const a = inks[Math.floor(rnd() * inks.length)], b = '#f2b63d', r = 14 + rnd() * 20, k = 6 + rnd() * 10, w = 2 + rnd() * 4;
  const q = `<path d="M0 0H50V${r}A${50 - r} ${50 - r} 0 0 0 ${r} 50H0Z" fill="${a}"/><circle cx="50" cy="50" r="${k}" fill="${b}"/><path d="M0 ${r + 8}Q${r + 8} ${r + 8} ${r + 8} 0" fill="none" stroke="#fffdf7" stroke-width="${w}"/><circle cx="${8 + rnd() * 6}" cy="${8 + rnd() * 6}" r="${3 + rnd() * 3}" fill="${b}"/>`;
  const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  s.setAttribute('viewBox', '0 0 100 100'); s.setAttribute('class', 'tile'); s.setAttribute('aria-hidden', 'true');
  s.innerHTML = '<rect width="100" height="100" fill="#fffdf7"/>' + ['', 'translate(100 0) scale(-1 1)', 'translate(0 100) scale(1 -1)', 'translate(100 100) scale(-1 -1)'].map(t => `<g transform="${t}">${q}</g>`).join('');
  return s;
}

let toastT; function toast(m) { $('toast').textContent = m; $('toast').hidden = false; clearTimeout(toastT); toastT = setTimeout(() => $('toast').hidden = true, 3800); }
const saveForm = () => Native.set('form', JSON.stringify(form));
const saveSongs = () => Native.set('songs', JSON.stringify(songs));

function show(p) {
  page = p;
  for (const s of ['criar', 'musicas', 'musica', 'def']) $('p-' + s).hidden = s !== p;
  document.querySelectorAll('nav button').forEach(b => b.dataset.p === (p === 'musica' ? 'musicas' : p) ? b.setAttribute('aria-current', 'page') : b.removeAttribute('aria-current'));
  $('main').scrollTop = 0;
  if (p === 'musicas') renderList();
  if (p === 'criar') $('setup').hidden = !!Native.get('hf');
  if (p === 'def') { $('hf').value = Native.get('hf'); $('gk').value = Native.get('gemini'); }
}
window.onBack = () => {
  if (!$('work').hidden) { cancelJob(); return true; }
  if (page === 'musica') { show('musicas'); return true; }
  if (page !== 'criar') { show('criar'); return true; }
  return false;
};

function renderForm() {
  document.querySelectorAll('#mode button').forEach(b => b.setAttribute('aria-pressed', b.dataset.v === form.mode));
  const t = $('text'); t.value = form[form.mode]; t.className = form.mode === 'letra' ? 'tall' : '';
  t.placeholder = form.mode === 'letra' ? 'Escreve ou cola a letra.\n\nPodes marcar as partes com [Verso], [Refrão] e [Ponte].' : 'Uma canção para os 40 anos da minha irmã, que adora o mar';
  $('styles').replaceChildren(...STYLES.filter((s, i) => all || i < 12 || form.styles.includes(s.pt)).map(s => {
    const b = el('button', { textContent: s.pt, onclick: () => {
      if (form.styles.includes(s.pt)) form.styles = form.styles.filter(x => x !== s.pt);
      else if (form.styles.length < 3) form.styles.push(s.pt);
      else return toast('Podes escolher até 3 estilos.');
      saveForm(); renderForm();
    } });
    b.setAttribute('aria-pressed', form.styles.includes(s.pt)); return b;
  }));
  $('more').textContent = all ? 'Ver menos estilos' : 'Ver todos os estilos';
}

function readForm() {
  const text = form[form.mode].trim(), v = VOICES[form.voice] || VOICES[0], l = LANGS[form.lang] || LANGS[0];
  if (!text) throw new AppError(form.mode === 'letra' ? 'Escreve a letra primeiro.' : 'Escreve uma frase primeiro.');
  return { mode: form.mode, text, styles: STYLES.filter(s => form.styles.includes(s.pt)), extra: form.extra.trim(), artist: form.artist.trim(),
    voice: { en: v[0] === 'none' ? '' : v[0], pt: v[1] }, instrumental: v[0] === 'none', lang: { code: l[0], name: l[1], en: l[2] }, seconds: +form.secs };
}
function fail(m) { $('err').textContent = m; $('err').hidden = false; $('err').scrollIntoView({ block: 'center' }); }

async function create() {
  $('err').hidden = true;
  let req; try { req = readForm(); } catch (e) { return fail(e.message); }
  const keys = { hf: Native.get('hf'), gemini: Native.get('gemini') };
  if (!keys.hf) { show('def'); return toast('Primeiro, cola aqui a chave do Hugging Face.'); }
  $('disc').replaceChildren(tile(req.text)); $('work').hidden = false; Native.keepScreen(true);
  const step = (m, p) => { $('step').textContent = m; if (typeof p === 'number') $('prog').value = p; else $('prog').removeAttribute('value'); };
  step('A ligar ao servidor');
  try {
    const s = await createSong(req, keys, step);
    songs.unshift(s); saveSongs(); $('work').hidden = true;
    showSong(s); play(s); if (s.notes.length) toast(s.notes[0]);
  } catch (e) {
    $('work').hidden = true;
    if (!job.cancelled) fail(e instanceof AppError ? e.message : 'Algo correu mal na app. Tenta de novo.');
    if (!(e instanceof AppError)) console.error(e);
  } finally { Native.keepScreen(false); }
}

function renderList() {
  $('list').replaceChildren(...(songs.length ? songs.map(s => {
    const o = el('button', { className: 'open', onclick: () => showSong(s) }, tile(s.id + s.title),
      el('div', { className: 't' }, el('b', { textContent: s.title }), el('span', { className: 'soft', textContent: s.styles.join(', ') || new Date(s.when).toLocaleDateString('pt-PT') })));
    const on = state.on && state.file === s.file;
    const p = el('button', { className: 'ico', onclick: () => play(s) }, icon(on ? ICON.pause : ICON.play));
    p.setAttribute('aria-label', (on ? 'Pausar ' : 'Tocar ') + s.title);
    return el('div', { className: 'song' }, o, p);
  }) : [el('p', { textContent: 'As músicas que criares aparecem aqui.' }), el('button', { className: 'link', textContent: 'Criar a primeira', onclick: () => show('criar') })]));
}

function showSong(s) {
  open = s; show('musica');
  const save = share => nativeCall(i => Native.save(i, s.file, s.title, share)).promise
    .then(() => share || toast('Guardada em Música / Cantiga.'), () => toast('Não foi possível guardar. Vê se há espaço livre.'));
  let armed = false;
  const del = el('button', { textContent: 'Apagar', onclick: () => {
    if (!armed) { armed = true; del.textContent = 'Apagar mesmo?'; return; }
    Native.remove(s.file); if (state.file === s.file) { state = { file: '', on: false }; $('bar').hidden = true; clearInterval(timer); }
    songs = songs.filter(x => x !== s); saveSongs(); show('musicas');
  } });
  const again = el('button', { textContent: 'Outra versão', onclick: () => { show('criar'); create(); } });
  const name = el('input', { value: s.title, onchange: () => { s.title = name.value.trim() || s.title; name.value = s.title; saveSongs(); } });
  name.setAttribute('aria-label', 'Título');
  const lyr = s.lyrics === '[Instrumental]' ? [] : [el('h2', { textContent: 'Letra' }), el('pre', { textContent: s.lyrics.replace(/\[Verse\]/g, '[Verso]').replace(/\[Pre-Chorus\]/g, '[Pré-refrão]').replace(/\[Chorus\]/g, '[Refrão]').replace(/\[Bridge\]/g, '[Ponte]') })];
  $('p-musica').replaceChildren(el('div', { className: 'big' }, tile(s.id + s.title)), name,
    el('div', { className: 'acts' }, el('button', { className: 'p', textContent: 'Descarregar', onclick: () => save(false) }), el('button', { textContent: 'Partilhar', onclick: () => save(true) }), again, del),
    ...lyr, el('h2', { textContent: 'Estilo usado' }), el('p', { className: 'soft', textContent: s.caption }));
}

/* ---------- Leitor ---------- */
function play(s) {
  if (state.file === s.file) { Native.toggle(); Native.poll(); return; }
  state = { file: s.file, on: true }; Native.play(s.file);
  $('bt').replaceChildren(tile(s.id + s.title)); $('bn').textContent = s.title; $('bar').hidden = false;
  clearInterval(timer); timer = setInterval(() => Native.poll(), 500); paint();
}
function paint() {
  $('pp').replaceChildren(icon(state.on ? ICON.pause : ICON.play)); $('pp').setAttribute('aria-label', state.on ? 'Pausar' : 'Tocar');
  if (!dragging && state.dur > 0) $('pos').value = state.pos / state.dur * 1000;
}
window.onPlayer = (type, d) => {
  const was = state.on;
  if (type === 'state') { if (d.file !== state.file) return; state = d; }
  else if (type === 'ended') { if (d !== state.file) return; state.on = false; }
  else { state = { file: '', on: false }; $('bar').hidden = true; clearInterval(timer); toast('Não foi possível tocar esta música.'); }
  paint(); if (was !== state.on && page === 'musicas') renderList();
};
$('pp').onclick = () => { Native.toggle(); Native.poll(); };
$('pos').oninput = () => dragging = true;
$('pos').onchange = () => { dragging = false; if (state.dur) Native.seek(Math.round($('pos').value / 1000 * state.dur)); };

/* ---------- Ligações ---------- */
$('voice').append(...VOICES.map((v, i) => el('option', { value: i, textContent: v[2] })));
$('lang').append(...LANGS.map((v, i) => el('option', { value: i, textContent: v[1] })));
for (const k of ['artist', 'extra', 'voice', 'lang', 'secs']) { $(k).value = form[k]; $(k).oninput = () => { form[k] = $(k).value; saveForm(); }; }
$('text').oninput = () => { form[form.mode] = $('text').value; saveForm(); };
document.querySelectorAll('#mode button').forEach(b => b.onclick = () => { form.mode = b.dataset.v; saveForm(); renderForm(); });
document.querySelectorAll('nav button').forEach(b => b.onclick = () => show(b.dataset.p));
document.querySelectorAll('[data-url]').forEach(b => b.onclick = () => Native.open(b.dataset.url));
$('more').onclick = () => { all = !all; renderForm(); };
$('goset').onclick = () => show('def');
$('go').onclick = create; $('stop').onclick = cancelJob;
$('gem').onclick = () => { $('err').hidden = true; let r; try { r = readForm(); } catch (e) { return fail(e.message); } Native.toGemini(geminiPrompt(r)); toast('Pedido copiado. Cola-o no Gemini.'); };
$('savekeys').onclick = () => {
  const hf = $('hf').value.trim();
  if (hf && !hf.startsWith('hf_')) return toast('A chave do Hugging Face começa por “hf_”.');
  Native.set('hf', hf); Native.set('gemini', $('gk').value.trim()); schemas.clear(); show('criar'); toast('Chaves guardadas.');
};
renderForm(); show('criar');
