import { renderer, index } from './render.js'
const $ = id => document.getElementById(id)
const audio = $('audio')
const names = ['Архив', 'С правками', '2.0', '2.1', '2.2']
const scenes = ['Тоннель','Галактика','Волна','Спираль','Туманность','Спектр']
const modes = ['Взрыв','Прыжок','Сжатие']
let generation=0, version=4, scores, draw, dirty=true, segment
const clock = ms => Math.floor(ms/60000)+':'+((ms%60000)/1000).toFixed(2).padStart(5,'0')
async function get(path) {
  const response=await fetch(path)
  if(!response.ok) throw Error('Сценарий недоступен. Запустите анализ 2.2 в Studio.')
  return response.json()
}
function choose(i){
  version=i
  Array.from($('variants').children).forEach((b,j)=>b.setAttribute('aria-pressed',String(i===j)))
  dirty=true
}
function button(text, action){
  const b=document.createElement('button')
  b.textContent=text
  b.onclick=action
  return b
}
async function load(){
  const token=++generation, id=$('track').value
  audio.pause()
  audio.src='/audio/'+id
  segment=null
  scores=null
  $('rows').replaceChildren()
  $('status').textContent='Загрузка…'
  const manual=report.some(row=>row.song===tracks[id])
  const next=await Promise.all(['?archive=true','','?v2=true','?v21=true','?source=true'].map(
    (q,i)=>i<2&&!manual?null:get('/score/'+id+q)))
  if(token!==generation)return
  Array.from($('variants').children).forEach((b,i)=>b.hidden=!next[i])
  if(!next[version]) choose(4)
  scores=next
  function playAt(ms,i){
    choose(i)
    segment=[Math.max(0,ms/1000-3), Math.min(scores[i].duration/1000,ms/1000+4)]
    audio.currentTime=segment[0]
    audio.play()
  }
  scores.forEach((s,i)=>{
    if(!s)return
    const row=document.createElement('div'), title=document.createElement('strong')
    title.textContent=names[i]+' · Дропы · '+s.lanes.drop.length
    row.append(title)
    for(const [ms,mode] of s.lanes.drop){
      const label=s.instrumental?.includes(ms)?'Инструментальный':modes[mode]
      const b=button(clock(ms)+' · '+label,()=>playAt(ms,i))
      b.title=modes[mode]
      row.append(b)
    }
    if(s.accents?.length){
      const details=document.createElement('details'),summary=document.createElement('summary')
      summary.textContent='Акценты · '+s.accents.length
      details.append(summary)
      for(const ms of s.accents) details.append(button(clock(ms),()=>playAt(ms,i)))
      row.append(details)
    }
    $('rows').append(row)
  })
  $('caption').textContent=!manual?'Для этой записи доступны три автоматические версии.':'«С правками» показывает сохранённый проект. Сравнение не меняет файлы игры.'
  dirty=true
}
function tick(){
  if(scores && (dirty || !audio.paused)){
    if(segment && $('loop').checked && audio.currentTime>=segment[1]) audio.currentTime=segment[0]
    const ms=Math.round(audio.currentTime*1000),score=scores[version]
    draw(score,ms)
    const keys=score.lanes.scene
    $('status').textContent=clock(ms)+' · '+scenes[keys[index(keys,ms)]?.[1]??0]
    dirty=false
  }
  requestAnimationFrame(tick)
}
window.onunhandledrejection=e=>$('status').textContent=e.reason.message
audio.onseeked=audio.onpause=window.onresize=()=>dirty=true
names.forEach((n,i)=>$('variants').append(button(n,()=>choose(i))))
choose(version)
const [tracks,report]=await Promise.all([get('/tracks'),get('/files/comparison.json')])
tracks.forEach((name,i)=>$('track').add(new Option(name,i)))
const requested=tracks.findIndex(name=>name===new URLSearchParams(location.search).get('track'))
if(requested>=0) $('track').value=requested
$('track').onchange=load
draw=await renderer($('sky'),$('field'))
tick()
await load()
const cue=Number(new URLSearchParams(location.search).get('cue'))
if(cue>0 && cue<scores[version].duration){
  segment=[Math.max(0,cue/1000-3),Math.min(scores[version].duration/1000,cue/1000+4)]
  $('loop').checked=true
  audio.currentTime=segment[0]
  dirty=true
}
