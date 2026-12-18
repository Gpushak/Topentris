const $ = id => document.getElementById(id)
const audio = document.querySelector('audio')
const dialog = document.querySelector('dialog')
const status = text => $('message').textContent = text
let pack, busy = false
async function api(route, body) {
  const file = body instanceof File
  const r = await fetch('/packs' + route, body ? {
    method:'POST', headers:{'x-void':'studio','content-type':file?'application/octet-stream':'application/json'},
    body:file?body:JSON.stringify(body)
  } : {})
  if (!r.ok) throw Error((await r.json()).detail || 'Ошибка чтения')
  return r.json()
}
async function run(fn) {
  if (busy) return
  busy = true
  document.querySelector('main').inert = true
  status('')
  try { await fn() }
  catch (e) { status(e.message) }
  finally { busy = false; document.querySelector('main').inert = false }
}
function button(text, action, title=text) {
  const b = document.createElement('button')
  b.textContent = text
  b.title = title
  b.onclick = () => run(action)
  return b
}
function stop() {
  audio.pause()
  audio.removeAttribute('src')
  audio.hidden = true
  $('now').textContent = ''
}
async function show(data) {
  if (pack?.id !== data?.id) stop()
  pack = data
  history.replaceState(null,'','/library'+(pack?'?pack='+pack.id:''))
  $('empty').hidden = !!pack
  $('project').hidden = !pack
  if (pack) draw()
  const all = await api('')
  $('list').replaceChildren(...all.sort((a,b)=>a.title.localeCompare(b.title)).map(p=>{
    const b = button(p.title+' · '+p.tracks.length, async()=>show(await api('/'+p.id)))
    b.classList.toggle('active',p.id===pack?.id)
    return b
  }))
}
async function edit(action, extra={}) {
  const updated = await api('/'+pack.id+'/edit',{action,...extra})
  await show(action==='delete'?null:updated)
}
function settings(title) {
  return edit('settings',{title, shuffle:$('shuffle').checked})
}
function draw() {
  $('title').textContent = pack.title
  $('shuffle').checked = pack.shuffle
  const n = pack.tracks.length
  const ready = pack.tracks.filter(t=>t.ready).length
  $('stats').textContent = 'Сценарии · '+ready+' / '+n
  $('zip').disabled = !n
  $('batch').disabled = !pack.tracks.some(t=>!t.ready && t.codec!=='m4a')
  $('rows').replaceChildren(...pack.tracks.map((t,i)=>{
    const base = '/'+pack.id+'/'+t.id
    const row = document.createElement('div')
    row.className = 'track'
    const name = document.createElement('div')
    name.textContent = (i+1)+'. '+t.name
    const meta = document.createElement('span')
    meta.className = t.ready?'ready':''
    meta.textContent = t.codec.toUpperCase()+' · '+(t.seconds?Math.floor(t.seconds/60)+':'+String(Math.floor(t.seconds%60)).padStart(2,'0')+' · ':'')+(t.ready?'✓ Сценарий':'Без сценария')
    name.append(meta)
    const up = button('↑',()=>edit('up',{id:t.id}),'Выше')
    const down = button('↓',()=>edit('down',{id:t.id}),'Ниже')
    up.disabled = !i
    down.disabled = i===n-1
    const open = button(t.ready?'Сценарий':'Анализ',async()=>{
      if (t.ready) location.assign('/editor?pack='+pack.id+'&track='+t.id)
      else await analyze([t])
    })
    open.disabled = !t.ready && t.codec==='m4a'
    row.append(button('▶',async()=>{
      audio.src = '/packs'+base+'/audio'
      audio.hidden = false
      $('now').textContent = t.name
      await audio.play()
    },'Слушать'),name,open,up,down,button('×',async()=>{
      if (confirm('Удалить из набора «'+t.name+'» вместе со сценарием?')) {
        stop()
        await edit('remove',{id:t.id})
      }
    },'Убрать трек'))
    return row
  }))
  if (!n) $('rows').textContent = 'Добавьте MP3, WAV, FLAC или Ogg с компьютера.'
}
async function analyze(items) {
  stop()
  const errors = []
  for (const [i,t] of items.entries()) {
    status('Анализ 2.2 · '+(i+1)+' / '+items.length+' · '+t.name)
    try { await api('/'+pack.id+'/'+t.id+'/analyze',{}); t.ready=true; draw() }
    catch(e) { errors.push(t.name+' · '+e.message) }
  }
  status(errors.length?errors.join(' / '):'Анализ завершён. Нажмите «Сценарий» для редактирования.')
}
$('create').onclick = $('first').onclick = ()=>run(async()=>{
  const title = prompt('Название нового набора')
  if (title) await show(await api('/new',{title}))
})
$('rename').onclick = ()=>run(async()=>{
  const title = prompt('Название набора',pack.title)
  if (title) await settings(title)
})
$('shuffle').onchange = ()=>run(async()=>{
  try { await settings(pack.title) } finally { $('shuffle').checked = pack.shuffle }
})
$('delete').onclick = ()=>run(async()=>{
  if (confirm('Удалить локальный проект «'+pack.title+'»? Сохранённые ZIP останутся.')) {
    stop()
    await edit('delete')
  }
})
$('open').onclick = $('import').onclick = ()=>$('archive').click()
$('add').onclick = ()=>$('songs').click()
$('archive').onchange = ()=>run(async()=>{
  const file = $('archive').files[0]
  $('archive').value = ''
  if (!file) return
  status('Проверяем ZIP…')
  await show(await api('/upload',file))
  status('Импортировано. Исходный ZIP не изменён.')
})
$('songs').onchange = ()=>run(async()=>{
  const files = [...$('songs').files]
  $('songs').value = ''
  const errors = []
  for (const f of files) {
    status('Добавление · '+f.name)
    try { pack = await api('/upload?pid='+pack.id+'&name='+encodeURIComponent(f.name),f) }
    catch(e) { errors.push(f.name+' · '+e.message) }
  }
  await show(pack)
  status(errors.join(' / '))
})
$('batch').onclick = ()=>run(()=>analyze(pack.tracks.filter(t=>!t.ready && t.codec!=='m4a')))
$('zip').onclick = ()=>{
  status('Подготовка ZIP. Сохраните архив и перенесите его на телефон.')
  location.assign('/packs/'+pack.id+'/zip')
}
$('help').onclick = ()=>dialog.showModal()
$('close').onclick = ()=>dialog.close()
const id = new URLSearchParams(location.search).get('pack')
run(async()=>{
  $('dev').hidden = !(await (await fetch('/capabilities')).json()).project
  await show(id?await api('/'+encodeURIComponent(id)):null)
})
