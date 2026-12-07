package br.edu.avaliacao;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/** Generates a complete, standalone interactive dashboard without external dependencies. */
final class HybridDashboard {
    private static final String TEMPLATE = """
<!doctype html>
<html lang="pt-BR">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="color-scheme" content="light">
  <title>Relatório de desempenho | JCRPGPD</title>
  <style>
    :root { --ink:#17253c; --muted:#687a90; --stroke:#e2e9ef; --bg:#f2f5f8; --panel:#fff; --blue:#3d65c5; --teal:#0f9b91; --amber:#d58a33; --green:#1d8568; --shadow:0 6px 26px rgba(20,35,52,.045); }
    * { box-sizing:border-box; }
    body { margin:0; background:var(--bg); font:15px/1.55 system-ui,-apple-system,"Segoe UI",Arial,sans-serif; color:var(--ink); }
    button { font:inherit; }
    .wrap { max-width:1200px; margin:0 auto; padding:28px 28px 64px; }
    .hero { background:#15243a; color:white; border-radius:20px; padding:36px 40px 32px; position:relative; overflow:hidden; }
    .hero:after { content:""; position:absolute; width:450px; height:450px; right:-170px; top:-265px; background:radial-gradient(circle,rgba(38,192,176,.25),transparent 70%); pointer-events:none; }
    .eyebrow { font-size:11px; font-weight:800; letter-spacing:.14em; text-transform:uppercase; color:#75d8ce; }
    h1 { font-size:clamp(27px,4vw,38px); line-height:1.15; margin:8px 0 10px; letter-spacing:-.035em; }
    .hero p { margin:0; color:#c7d4df; max-width:720px; font-size:15px; }
    .meta { display:flex; flex-wrap:wrap; gap:9px; margin-top:26px; }
    .meta span { border:1px solid rgba(255,255,255,.19); color:#e3eef5; border-radius:7px; padding:6px 11px; font-size:12px; }
    .topline { display:flex; justify-content:space-between; align-items:end; gap:12px; margin:30px 0 14px; flex-wrap:wrap; }
    .sectiontag { margin:0; font-size:11px; font-weight:800; letter-spacing:.10em; text-transform:uppercase; color:var(--muted); }
    .switch { display:flex; background:white; border:1px solid var(--stroke); border-radius:11px; padding:4px; gap:4px; }
    .switch button { border:0; border-radius:7px; background:transparent; padding:9px 15px; cursor:pointer; color:#56677a; font-weight:650; font-size:13px; }
    .switch button[aria-selected="true"] { color:white; background:#244765; box-shadow:0 3px 8px rgba(0,0,0,.10); }
    .kpis { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); gap:14px; }
    .kpi { background:var(--panel); border:1px solid var(--stroke); border-radius:14px; padding:20px 21px 17px; box-shadow:var(--shadow); min-height:131px; }
    .kpi label { display:block; font-size:12px; color:var(--muted); font-weight:650; }
    .kpi .number { font-weight:770; font-size:clamp(23px,2.6vw,30px); letter-spacing:-.04em; margin:4px 0; font-variant-numeric:tabular-nums; }
    .kpi .detail { font-size:12px; color:var(--muted); }
    .kpi .number.em { color:#137e75; }
    .insight { background:#e9f2f1; border:1px solid #cfe4e1; padding:17px 20px; border-radius:12px; margin:15px 0 24px; display:flex; gap:13px; align-items:start; }
    .insight .label { flex:0 0 auto; color:#127b72; font-size:12px; font-weight:800; letter-spacing:.02em; }
    .insight p { margin:0; font-size:13px; color:#254b4a; }
    .grid { display:grid; grid-template-columns:1.14fr .86fr; gap:16px; margin-top:16px; }
    .card { background:var(--panel); border:1px solid var(--stroke); border-radius:15px; padding:23px 24px; min-width:0; box-shadow:var(--shadow); }
    .card h2 { font-size:17px; margin:0 0 4px; letter-spacing:-.015em; }
    .sub { color:var(--muted); font-size:12px; margin:0 0 20px; }
    .legend { display:flex; flex-wrap:wrap; column-gap:18px; row-gap:7px; color:#526477; font-size:11px; margin:13px 0 17px; }
    .legend span { display:inline-flex; align-items:center; gap:6px; }
    .dot { display:inline-block; width:9px; height:9px; border-radius:3px; background:currentColor; }
    .rowbar { display:grid; grid-template-columns:147px 1fr 68px; align-items:center; gap:10px; margin:10px 0; }
    .barlabel { font-size:12px; font-weight:650; line-height:1.2; }
    .barlabel small { display:block; font-size:10px; color:var(--muted); font-weight:450; margin-top:3px; }
    .track { height:19px; background:#eff3f6; border-radius:5px; overflow:hidden; }
    .fill { height:100%; border-radius:5px; min-width:2px; transition:width .25s; }
    .barvalue { font-size:12px; font-weight:700; text-align:right; font-variant-numeric:tabular-nums; }
    .bestflag { display:inline-block; border-radius:3px; padding:1px 5px; margin-left:4px; background:#e4f4ef; color:#168066; font-size:10px; vertical-align:1px; }
    .divider-title { font-weight:800; font-size:11px; color:#6c7f91; padding-top:10px; margin-top:13px; border-top:1px solid #edf1f5; text-transform:uppercase; letter-spacing:.05em; }
    .divider-title:first-of-type { margin-top:0; padding-top:0; border:0; }
    .chart-svg { width:100%; height:auto; display:block; overflow:visible; }
    .chart-note { margin-top:9px; color:var(--muted); font-size:11px; }
    .allocation { display:flex; flex-direction:column; gap:21px; padding:6px 0; }
    .splithead { display:flex; align-items:baseline; justify-content:space-between; margin-bottom:8px; gap:8px; }
    .splithead strong { font-size:13px; }
    .splithead small { color:var(--muted); font-size:11px; }
    .stacked { display:flex; height:30px; border-radius:6px; overflow:hidden; background:#dfe6eb; }
    .stacked div { display:flex; align-items:center; justify-content:center; min-width:0; color:white; font-weight:750; font-size:11px; white-space:nowrap; }
    .splitcaption { display:flex; justify-content:space-between; font-size:11px; color:var(--muted); margin-top:7px; }
    .range-row { display:grid; grid-template-columns:145px minmax(0,1fr) 93px; align-items:center; gap:10px; margin:12px 0; }
    .range-label { font-size:11px; font-weight:650; }
    .range-track { height:18px; background:#f0f3f6; border-radius:4px; position:relative; }
    .range-line { position:absolute; height:3px; border-radius:3px; top:8px; background:var(--blue); }
    .range-tick { position:absolute; width:2px; height:11px; top:4px; background:var(--blue); }
    .range-med { position:absolute; width:11px; height:11px; border:2px solid white; border-radius:50%; top:4px; transform:translateX(-50%); box-shadow:0 0 0 1px #d8e2e9; }
    .range-value { font-size:10px; color:var(--muted); text-align:right; white-space:nowrap; }
    details { background:white; margin-top:17px; border:1px solid var(--stroke); border-radius:14px; overflow:hidden; }
    summary { cursor:pointer; padding:17px 23px; font-weight:750; color:#2e4357; }
    .tablewrap { overflow-x:auto; padding:0 18px 16px; }
    table { border-collapse:collapse; width:100%; min-width:760px; font-size:12px; }
    th { color:#506477; text-align:left; padding:10px 8px; background:#f2f5f8; white-space:nowrap; font-size:11px; }
    td { padding:10px 8px; border-bottom:1px solid #edf0f4; font-variant-numeric:tabular-nums; }
    .pill { padding:3px 7px; border-radius:5px; background:#e9f5ef; color:#19765b; font-size:11px; font-weight:650; }
    .footer { margin-top:19px; border-top:1px solid #dce5ec; padding-top:15px; color:#657789; font-size:12px; display:flex; justify-content:space-between; gap:20px; flex-wrap:wrap; }
    .footnote { margin-top:15px; font-size:12px; color:#718194; }
    .download { display:inline-flex; align-items:center; gap:6px; font-size:12px; font-weight:700; color:#196e75; text-decoration:none; }
    .muted { color:var(--muted); }
    @media (max-width:950px) { .grid { grid-template-columns:1fr; } .kpis { grid-template-columns:repeat(2,minmax(0,1fr)); } }
    @media (max-width:600px) { .wrap { padding:12px 13px 36px; } .hero { padding:27px 22px; border-radius:13px; } .kpis { gap:9px; } .kpi { padding:15px; min-height:112px; } .card { padding:20px 14px; } .topline { align-items:start; flex-direction:column; } .switch { width:100%; } .switch button { flex:1; padding:9px 8px; } .rowbar { grid-template-columns:116px 1fr 54px; gap:6px; } .range-row { grid-template-columns:106px 1fr 75px; gap:6px; } .barlabel { font-size:11px; } }
    @media print { body { background:white; } .wrap { max-width:none; padding:0; } .hero { -webkit-print-color-adjust:exact; print-color-adjust:exact; } .card,.kpi { box-shadow:none; break-inside:avoid; } .switch, .download { display:none; } details { break-inside:avoid; } }
  </style>
</head>
<body>
<div class="wrap">
  <header class="hero">
    <div class="eyebrow">JCRPGPD · Programação paralela e distribuída</div>
    <h1>Relatório de desempenho</h1>
    <p>Comparação dos modos de processamento concorrente e paralelo, com e sem afinidade, na arquitetura VPS + computador cliente.</p>
    <div class="meta" id="meta"></div>
  </header>
  <div class="topline">
    <div><p class="sectiontag">Resultados por exercício</p></div>
    <div class="switch" role="tablist" aria-label="Exercício analisado">
      <button type="button" role="tab" id="btn-squares" aria-selected="true" onclick="setOperation('squares')">Soma dos quadrados</button>
      <button type="button" role="tab" id="btn-primes" aria-selected="false" onclick="setOperation('primes')">Contagem de primos</button>
    </div>
  </div>
  <section class="kpis" id="kpis" aria-label="Principais indicadores"></section>
  <div class="insight"><strong class="label">LEITURA DO TESTE</strong><p id="insight"></p></div>
  <section class="grid">
    <div class="card"><h2>Tempo de execução por cenário</h2><p class="sub">Mediana das repetições, em milissegundos. Barras menores representam maior velocidade.</p><div class="legend" id="legend"></div><div id="bars"></div></div>
    <div class="card"><h2>Aceleração em relação à referência</h2><p class="sub">Speedup = tempo de referência ÷ tempo do cenário. Valores abaixo de 1 significam pior desempenho.</p><div id="speedup"></div><div class="chart-note">Linha pontilhada: desempenho da referência (1 Worker concorrente).</div></div>
  </section>
  <section class="grid">
    <div class="card"><h2>Quem processou os números?</h2><p class="sub">Distribuição do trabalho entre as duas máquinas. Percentuais calculados a partir da mediana dos números processados em cada configuração.</p><div id="split" class="allocation"></div><p class="footnote">Em 1 Worker, apenas a VPS participa. Nos cenários distribuídos, a alocação é dinâmica; a divisão pode não ser igual.</p></div>
    <div class="card"><h2>Estabilidade entre repetições</h2><p class="sub">Intervalo entre o menor e o maior tempo medido. O ponto representa a mediana.</p><div id="ranges"></div></div>
  </section>
  <section class="card" id="compute-panel">
    <h2>Tempo de cálculo e tempo residual</h2>
    <p class="sub">O cálculo crítico representa o maior tempo acumulado de cálculo entre os Workers. O residual é a diferença para o tempo total; inclui rede, filas, sincronização e gerenciamento — NÃO é uma medição isolada de latência.</p>
    <div id="compute-breakdown"></div>
  </section>
  <details><summary>Ver todos os resultados numéricos</summary><div class="tablewrap"><table><thead><tr><th>Workers</th><th>Estratégia</th><th>Afinidade</th><th>Mediana</th><th>Menor / maior</th><th>Speedup</th><th>Execuções válidas</th></tr></thead><tbody id="table-body"></tbody></table></div></details>
  <div class="footer">
    <div><strong>Metodologia.</strong> 1 Worker = 1 VPS; 2 Workers = 1 VPS + 1 PC; 4 Workers = 2 VPS + 2 PC. Os tempos incluem comunicação TCP, cálculo e agregação, mas não a inicialização das JVMs. O resultado foi validado em cada repetição.</div>
    <a class="download" id="csv-link" href="resultados.csv">Dados completos (CSV) ↗</a>
  </div>
  <p class="footnote">Este relatório descreve o desempenho neste ambiente e com esta carga. Uma máquina adicional pode introduzir latência; para avaliar escalabilidade, repita os testes com cargas maiores e analise também a rede. A eficiência do CSV original usa como denominador o total de threads configuradas e não representa necessariamente o uso efetivo dos núcleos.</p>
</div>
<script>
'use strict';
function parseCsvBase64(data) {
 const bytes=Uint8Array.from(atob(data),c=>c.charCodeAt(0));
 const csv=new TextDecoder('utf-8').decode(bytes);
 const all=[]; let fields=[],field='',quoted=false;
 for(let i=0;i<csv.length;i++) {
  const c=csv[i];
  if(c==='"') { if(quoted&&csv[i+1]==='"'){field+='"';i++;}else quoted=!quoted; }
  else if(c===','&&!quoted){fields.push(field);field='';}
  else if((c==='\\n'||c==='\\r')&&!quoted){
   if(c==='\\r'&&csv[i+1]==='\\n')i++;
   fields.push(field);field='';
   if(fields.some(x=>x!==''))all.push(fields);
   fields=[];
  } else field+=c;
 }
 if(field||fields.length){fields.push(field);all.push(fields);}
 const headers=all.shift()||[];
 return all.map(cols=>Object.fromEntries(headers.map((h,i)=>[h,cols[i]??''])));
}
const DADOS = __DADOS_JSON__;
const nomes = {squares:'Soma dos quadrados',primes:'Contagem de primos'};
const estrategias = [
  {mode:'concurrent',aff:false,name:'Concorrente',color:'#3d65c5'},
  {mode:'parallel',aff:false,name:'Paralelo',color:'#0f9b91'},
  {mode:'parallel',aff:true,name:'Paralelo + afinidade',color:'#d58a33'}
];
const fmt = (n,d=1) => Number(n).toLocaleString('pt-BR',{minimumFractionDigits:d,maximumFractionDigits:d});
const fmtInt = n => Number(n).toLocaleString('pt-BR');
const ms = s => fmt(s*1000,1)+' ms';
const esc = s => String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const med = x => { const a=[...x].sort((a,b)=>a-b); return a.length?((a[(a.length-1)>>1]+a[a.length>>1])/2):NaN; };
let operation = DADOS.some(x=>x.operacao==='squares')?'squares':'primes';
function aggregate(op) {
 const all = DADOS.filter(x=>x.operacao===op);
 const groups = [];
 for (const w of [1,2,4]) for (const s of estrategias) {
  const subset=all.filter(x=>Number(x.workers)===w && x.modo===s.mode && String(x.afinidade)===(s.aff?'true':'false'));
  if (!subset.length) continue;
  const valid=subset.filter(x=>x.status==='OK' && Number.isFinite(Number(x.tempo_s)) && x.tempo_s!=='');
  const times=valid.map(x=>Number(x.tempo_s));
  const complete=valid.length===subset.length;
  groups.push({w,s,rows:subset,valid,complete,median:complete?med(times):NaN,min:times.length?Math.min(...times):NaN,max:times.length?Math.max(...times):NaN,cloudShare:valid.length?med(valid.map(x=>Number(x.numeros_vps)/Number(x.N))):NaN});
 }
 const base=groups.find(x=>x.w===1&&x.s.mode==='concurrent');
 const baseline=base?.median ?? NaN;
 groups.forEach(x=>x.speedup=baseline/x.median);
 return {all,groups,baseline,expected:all.length};
}
function setOperation(next) { operation=next; render(); }
window.setOperation=setOperation;
function legend() {document.getElementById('legend').innerHTML=estrategias.map(s=>`<span><i class="dot" style="color:${s.color}"></i>${s.name}</span>`).join('');}
function render() {
 for (const op of ['squares','primes']) document.getElementById('btn-'+op).setAttribute('aria-selected',String(op===operation));
 const a=aggregate(operation); const valid=a.all.filter(x=>x.status==='OK').length;
 const best=a.groups.filter(x=>Number.isFinite(x.median)).sort((x,y)=>x.median-y.median)[0];
 const gain=best&&a.baseline? a.baseline/best.median:NaN;
 const n=a.all.length?Number(a.all[0].N):0,block=a.all.length?Number(a.all[0].bloco):0;
 const reps=Math.max(0,...a.all.map(x=>Number(x.repeticao)));
 document.getElementById('meta').innerHTML=`<span>N = ${fmtInt(n)}</span><span>Blocos de ${fmtInt(block)}</span><span>${reps} repetições por cenário</span><span>${a.groups.length} configurações</span><span>VPS + PC via TCP</span>`;
 document.getElementById('kpis').innerHTML=`
  <div class="kpi"><label>Melhor tempo mediano</label><div class="number em">${best?ms(best.median):'—'}</div><div class="detail">${best?best.s.name+' · '+best.w+' Worker'+(best.w>1?'s':''):'Sem dados válidos'}</div></div>
  <div class="kpi"><label>Referência (1 Worker, concorrente)</label><div class="number">${Number.isFinite(a.baseline)?ms(a.baseline):'—'}</div><div class="detail">Execução exclusiva na VPS</div></div>
  <div class="kpi"><label>Melhor aceleração</label><div class="number">${Number.isFinite(gain)?fmt(gain,2)+'×':'—'}</div><div class="detail">Em comparação à referência</div></div>
  <div class="kpi"><label>Execuções corretas</label><div class="number">${valid} / ${a.all.length}</div><div class="detail">Resultado matemático validado</div></div>`;
 const two=a.groups.filter(x=>x.w>1 && Number.isFinite(x.median));
 const minDist=two.sort((x,y)=>x.median-y.median)[0];
 const slowdown=minDist&&best?minDist.median/best.median:NaN;
 document.getElementById('insight').textContent=best?(best.w===1 ? `O cenário mais rápido foi ${best.s.name.toLowerCase()} com 1 Worker (${ms(best.median)}). O melhor cenário distribuído, com ${minDist?.w??'—'} Workers, levou ${minDist?ms(minDist.median):'—'}${Number.isFinite(slowdown)?` — ${fmt(slowdown,2)} vez(es) o tempo do melhor cenário`:''}. Nesta carga, o custo da comunicação e do gerenciamento pode superar o ganho de dividir a tarefa pela rede.` : `O melhor resultado foi obtido com ${best.w} Workers, no modo ${best.s.name.toLowerCase()}. O ganho deve ser interpretado em conjunto com a carga e a comunicação TCP.`):'Não há dados válidos suficientes para concluir.';
 renderBars(a,best); renderSpeedup(a); renderSplit(a); renderRanges(a); renderTable(a); renderCompute(a);
}
function renderCompute(a) {
 const el=document.getElementById('compute-breakdown');
 if(!a.all.some(r=>r.tempo_calculo_critico_s!==undefined&&r.tempo_calculo_critico_s!=='')) {
  el.textContent='Este CSV foi criado antes de existir a instrumentação de tempo de cálculo. Execute um benchmark com o cliente e agente atualizados.';
  return;
 }
 const selected=a.groups.filter(g=>g.complete&&g.valid.length&&Number.isFinite(g.median));
 const max=Math.max(0.00001,...selected.map(g=>g.median));
 el.innerHTML='<div class="legend"><span><i class="dot" style="color:#138e85"></i>Cálculo crítico</span><span><i class="dot" style="color:#d58a33"></i>Residual (rede + outros custos)</span></div>'+selected.map(g=>{
   const c=med(g.valid.map(r=>+r.tempo_calculo_critico_s)),r=med(g.valid.map(r=>+r.tempo_residual_s)),t=g.median;
   const wc=Math.max(0,c/max*100),wr=Math.max(0,r/max*100);
   const label=g.w+' Worker'+(g.w>1?'s':'')+' · '+(g.s.aff?'Par. + afin.':g.s.mode==='parallel'?'Paralelo':'Conc.');
   return `<div class="rowbar"><div class="barlabel">${label}</div><div class="track" style="display:flex"><div class="fill" style="width:${wc}%;background:#138e85;border-radius:0"></div><div class="fill" style="width:${wr}%;background:#d58a33;border-radius:0"></div></div><div class="barvalue">${ms(t)}</div></div>`;
 }).join('');
}
function renderBars(a,best) {
 const max=Math.max(0,...a.groups.map(g=>g.median).filter(Number.isFinite));
 let html=''; for(const w of [1,2,4]) {
  html+=`<div class="divider-title">${w} Worker${w>1?'s':''} <span class="muted">· ${w===1?'somente VPS':w===2?'VPS + PC':'2 VPS + 2 PC'}</span></div>`;
  for(const g of a.groups.filter(g=>g.w===w)) {
   const name=g.s.name.replace(' + afinidade',' + afin.'); const width=Number.isFinite(g.median)?Math.max(1,100*g.median/max):0;
   html+=`<div class="rowbar"><div class="barlabel">${name}${g===best?'<span class="bestflag">Melhor</span>':''}</div><div class="track" title="${esc(g.s.name)}; ${g.w} Workers; ${ms(g.median)}"><div class="fill" style="width:${width}%;background:${g.s.color}"></div></div><div class="barvalue">${Number.isFinite(g.median)?ms(g.median):'—'}</div></div>`;
  }
 }
 document.getElementById('bars').innerHTML=html;
}
function renderSpeedup(a) {
 const values=a.groups.map(g=>g.speedup).filter(Number.isFinite);
 const ymax=Math.max(1.5,Math.ceil(Math.max(...values,1)*2)/2); const W=520,H=258,left=51,right=20,top=22,bottom=42;
 const px=w=>left+(w===1?0:w===2?.5:1)*(W-left-right);const py=y=>top+(ymax-y)*(H-top-bottom)/ymax;
 let s=`<svg class="chart-svg" viewBox="0 0 ${W} ${H}" role="img" aria-label="Gráfico de linhas da aceleração para um, dois e quatro Workers">`;
 for(let i=0;i<=4;i++){const y=ymax*i/4; s+=`<line x1="${left}" x2="${W-right}" y1="${py(y)}" y2="${py(y)}" stroke="#e7edf2" stroke-width="1"/><text x="${left-8}" y="${py(y)+4}" text-anchor="end" fill="#77889a" font-size="11">${fmt(y,1)}×</text>`;}
 s+=`<line x1="${left}" x2="${W-right}" y1="${py(1)}" y2="${py(1)}" stroke="#637a90" stroke-width="1.5" stroke-dasharray="5 5"/>`;
 for(const w of [1,2,4]) s+=`<text x="${px(w)}" y="${H-17}" text-anchor="middle" font-size="11" fill="#63778d">${w} Worker${w>1?'s':''}</text>`;
 for(const st of estrategias) {
  const pts=a.groups.filter(g=>g.s===st && Number.isFinite(g.speedup)).map(g=>[px(g.w),py(g.speedup),g.speedup,g.w]);
  if(pts.length>1)s+=`<polyline points="${pts.map(p=>p.slice(0,2).join(',')).join(' ')}" fill="none" stroke="${st.color}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>`;
  for(const [x,y,v,w] of pts) s+=`<circle cx="${x}" cy="${y}" r="5" fill="${st.color}" stroke="white" stroke-width="2"><title>${st.name}, ${w} Worker(s): ${fmt(v,2)}×</title></circle>`;
 }
 s+='</svg>';document.getElementById('speedup').innerHTML=s+`<div class="legend">${estrategias.map(s=>`<span><i class="dot" style="color:${s.color}"></i>${s.name}</span>`).join('')}</div>`;
}
function renderSplit(a) {
 let html='';
 for(const w of [1,2,4]) {
  const g=a.groups.find(x=>x.w===w&&x.s.mode==='parallel'&&!x.s.aff);
  if(!g || !Number.isFinite(g.cloudShare))continue;
  const cloud=Math.max(0,Math.min(100,g.cloudShare*100)),pc=100-cloud;
  html+=`<div><div class="splithead"><strong>${w} Worker${w>1?'s':''} · paralelo sem afinidade</strong><small>${w===1?'1 VPS':w===2?'1 VPS + 1 PC':'2 VPS + 2 PC'}</small></div><div class="stacked"><div style="width:${cloud}%;background:#3d65c5">${cloud>=14?fmt(cloud,0)+'%':''}</div><div style="width:${pc}%;background:#0f9b91">${pc>=14?fmt(pc,0)+'%':''}</div></div><div class="splitcaption"><span>VPS ${fmt(cloud,0)}%</span><span>PC ${fmt(pc,0)}%</span></div></div>`;
 }
 document.getElementById('split').innerHTML=html;
}
function renderRanges(a) {
 const max=Math.max(.001,...a.groups.map(g=>g.max).filter(Number.isFinite));
 const pct=n=>Math.max(0,Math.min(100,n/max*100));
 document.getElementById('ranges').innerHTML=a.groups.map(g=>{
  const name=`${g.w} Worker${g.w>1?'s':''} · ${g.s.mode==='concurrent'?'Conc.':g.s.aff?'Par. + afin.':'Paralelo'}`;
  if(!Number.isFinite(g.median))return '';
  return `<div class="range-row"><div class="range-label">${name}</div><div class="range-track"><div class="range-line" style="left:${pct(g.min)}%;width:${Math.max(.4,pct(g.max)-pct(g.min))}%;background:${g.s.color}"></div><i class="range-tick" style="left:${pct(g.min)}%;background:${g.s.color}"></i><i class="range-tick" style="left:${pct(g.max)}%;background:${g.s.color}"></i><i class="range-med" style="left:${pct(g.median)}%;background:${g.s.color}"></i></div><div class="range-value">${ms(g.min)}–${ms(g.max)}</div></div>`;
 }).join('');
}
function renderTable(a) {
 document.getElementById('table-body').innerHTML=a.groups.map(g=>`<tr><td>${g.w}</td><td>${g.s.name}</td><td>${g.s.aff?'Sim':'Não'}</td><td><strong>${Number.isFinite(g.median)?ms(g.median):'—'}</strong></td><td>${Number.isFinite(g.min)?ms(g.min)+' / '+ms(g.max):'—'}</td><td>${Number.isFinite(g.speedup)?fmt(g.speedup,2)+'×':'—'}</td><td><span class="pill">${g.valid.length}/${g.rows.length}</span></td></tr>`).join('');
}
legend(); render();
</script>
</body>
</html>
""";

    static void generate(Path csvPath, Path htmlPath) throws IOException {
        String base64 = Base64.getEncoder().encodeToString(Files.readAllBytes(csvPath));
        String script = "parseCsvBase64('" + base64 + "')";
        String html = TEMPLATE.replace("__DADOS_JSON__", script);
        Files.writeString(htmlPath, html, StandardCharsets.UTF_8);
    }

    // Allows regenerating existing CSV reports without rerunning a benchmark.
    public static void main(String[] args) throws IOException {
        Path csv = args.length > 0 ? Path.of(args[0]) : Path.of("resultados.csv");
        Path html = args.length > 1 ? Path.of(args[1]) : csv.resolveSibling("resultados.html");
        generate(csv, html);
        System.out.println("Relatorio gerado: " + html.toAbsolutePath());
    }
}
