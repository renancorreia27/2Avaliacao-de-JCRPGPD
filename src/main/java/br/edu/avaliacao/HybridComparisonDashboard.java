package br.edu.avaliacao;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/** Relatorio consolidado, autonomo e inteiramente em PT-BR. */
final class HybridComparisonDashboard {
    private static final String TEMPLATE = """
<!doctype html>
<html lang="pt-BR">
<head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Comparativo de cargas | JCRPGPD</title>
<style>
:root{--bg:#f2f5f8;--ink:#213348;--muted:#63768c;--border:#dfE7ed;--dark:#16283f;--blue:#3e6ac5;--teal:#138e85;--amber:#d88c42}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:14px/1.55 system-ui,-apple-system,'Segoe UI',Arial,sans-serif}.wrap{max-width:1180px;margin:auto;padding:26px 24px 72px}
.hero{border-radius:17px;background:var(--dark);color:#fff;padding:35px 40px}.overline{font-size:12px;letter-spacing:.12em;text-transform:uppercase;color:#78d4ce;font-weight:750}h1{font-size:34px;letter-spacing:-.03em;line-height:1.18;margin:8px 0 14px}.hero p{color:#cbd7e2;max-width:720px;margin:0}
.controls{display:flex;align-items:center;justify-content:space-between;gap:14px;flex-wrap:wrap;margin:24px 0 17px}.tabs{display:flex;gap:5px;border:1px solid var(--border);border-radius:9px;padding:4px;background:white}.tabs button{border:0;background:transparent;border-radius:6px;padding:9px 15px;cursor:pointer;color:#526579;font:inherit;font-weight:650}.tabs button.active{background:#244866;color:#fff}
.grid{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:14px}.card{background:#fff;border:1px solid var(--border);border-radius:13px;padding:20px 21px;margin-bottom:15px}.card h2{font-size:17px;margin:0 0 6px}.card .desc{font-size:12px;color:var(--muted);margin:0 0 14px}.kpi-label{font-size:12px;font-weight:650;color:var(--muted)}.kpi-val{font-size:28px;font-weight:750;letter-spacing:-.035em;margin-top:7px}.kpi-sub{font-size:12px;color:var(--muted)}
.panel{margin-bottom:16px}.panelhead{display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap}.panelhead small{color:var(--muted)}.chart-row{display:grid;grid-template-columns:145px 1fr 95px;align-items:center;gap:12px;margin:12px 0}.chart-row strong{font-size:12px}.chart-row small{color:var(--muted);font-size:10px;display:block}.track{height:21px;background:#edf2f6;border-radius:5px;overflow:hidden}.fill{height:100%;border-radius:5px}.number{font-variant-numeric:tabular-nums;font-weight:720;text-align:right;font-size:12px}.note{color:var(--muted);font-size:12px}.note strong{color:#374c60}
.summary{border-left:4px solid #148c80;background:#e9f3f2;padding:16px 20px;border-radius:9px;margin:0 0 16px;color:#274b49}table{border-collapse:collapse;width:100%;min-width:700px;font-size:12px}td,th{text-align:left;padding:10px 11px;border-bottom:1px solid #eef2f5}th{background:#f0f4f8;color:#526476}.scroll{overflow-x:auto}a{color:#0b7381;text-decoration:none;font-weight:650}a:hover{text-decoration:underline}.links{display:flex;gap:16px;flex-wrap:wrap;margin:15px 0}.fine{font-size:12px;color:var(--muted);margin-top:25px}.pill{border-radius:5px;padding:3px 7px;background:#e7f3ec;color:#116c52;font-weight:650}
@media(max-width:790px){.grid{grid-template-columns:1fr}.wrap{padding:14px}.hero{padding:27px 25px}.chart-row{grid-template-columns:98px 1fr 80px;gap:8px}h1{font-size:28px}}
</style>
</head>
<body><div class="wrap">
<header class="hero"><div class="overline">JCRPGPD · Programação paralela e distribuída</div><h1>Como o desempenho muda com a carga?</h1><p>Benchmark comparativo com três tamanhos de problema, modos concorrente e paralelo, com e sem afinidade. Relatório gerado automaticamente no computador cliente.</p></header>
<div class="controls"><strong>Selecione o exercício:</strong><div class="tabs"><button id="q" class="active" onclick="changeOp('squares')">Soma dos quadrados</button><button id="p" onclick="changeOp('primes')">Contagem de primos</button></div></div>
<section class="grid" id="cards"></section><section class="summary" id="insight"></section><div id="charts"></div>
<section class="card"><h2>Resumo numérico de cada carga</h2><p class="desc">Os tempos são medianas de repetições válidas; menor é melhor.</p><div class="scroll"><table><thead><tr><th>Perfil</th><th>N</th><th>1 Worker (VPS)</th><th>2 Workers</th><th>4 Workers</th><th>Melhor configuração</th><th>Execuções corretas</th></tr></thead><tbody id="table"></tbody></table></div></section>
<div class="links"><a href="leve/resultados.html">Relatório leve</a><a href="medio/resultados.html">Relatório médio</a><a href="pesado/resultados.html">Relatório pesado</a><a href="comparativo.csv">Baixar CSV consolidado</a></div>
<p class="fine"><strong>Como interpretar:</strong> 1 Worker = somente VPS; 2 Workers = 1 VPS + 1 PC; 4 Workers = 2 VPS + 2 PC. Portanto, os resultados medem o aumento de Workers e a introdução de comunicação pela internet. O tempo total inclui TCP, cálculos e consolidação. O maior tempo acumulado de cálculo de um Worker é uma referência de trabalho computacional, não uma medição isolada de latência. O tempo residual inclui comunicação, escalonamento, filas e gerenciamento, e não deve ser chamado simplesmente de latência da rede.</p>
</div>
<script>
'use strict';
function parseB64(v){const csv=new TextDecoder().decode(Uint8Array.from(atob(v),c=>c.charCodeAt(0)));let rows=[],row=[],field='',q=false;for(let i=0;i<csv.length;i++){const c=csv[i];if(c==='"'){if(q&&csv[i+1]==='"'){field+='"';i++}else q=!q}else if(c===','&&!q){row.push(field);field=''}else if((c==='\\n'||c==='\\r')&&!q){if(c==='\\r'&&csv[i+1]==='\\n')i++;row.push(field);if(row.some(x=>x!==''))rows.push(row);row=[];field=''}else field+=c;}if(row.length||field){row.push(field);rows.push(row);}const head=rows.shift()||[];return rows.map(r=>Object.fromEntries(head.map((k,i)=>[k,r[i]||''])));}
const rows=__DADOS__;let operation='squares';const types=[{mode:'concurrent',aff:'false',text:'Concorrente',color:'#3e6ac5'},{mode:'parallel',aff:'false',text:'Paralelo',color:'#138e85'},{mode:'parallel',aff:'true',text:'Paralelo com afinidade',color:'#d88c42'}];
const labels={leve:'Leve',medio:'Médio',pesado:'Pesado'};const sizes=['leve','medio','pesado'];const fmt=(n,d=2)=>Number(n).toLocaleString('pt-BR',{minimumFractionDigits:d,maximumFractionDigits:d});const ms=s=>isFinite(s)?fmt(s*1000,1)+' ms':'—';const integer=x=>Number(x).toLocaleString('pt-BR');const median=a=>{a.sort((x,y)=>x-y);return a.length?(a[(a.length-1)>>1]+a[a.length>>1])/2:NaN};
function groups(profile){const all=rows.filter(r=>r.perfil===profile && r.operacao===operation);let result=[];for(const w of [1,2,4])for(const t of types){const sample=all.filter(r=>Number(r.workers)===w&&r.modo===t.mode&&r.afinidade===t.aff);const ok=sample.filter(r=>r.status==='OK'&&r.tempo_s!=='');result.push({w,t,count:sample.length,valid:ok.length,time:sample.length&&sample.length===ok.length?median(ok.map(r=>+r.tempo_s)):NaN,critical:ok.length?median(ok.map(r=>+r.tempo_calculo_critico_s)):NaN,residual:ok.length?median(ok.map(r=>+r.tempo_residual_s)):NaN});}const best=w=>result.filter(g=>g.w===w&&isFinite(g.time)).sort((a,b)=>a.time-b.time)[0];return{all,result,best,baseline:result.find(g=>g.w===1&&g.t.mode==='concurrent')};}
function changeOp(op){operation=op;document.querySelector('#q').classList.toggle('active',op==='squares');document.querySelector('#p').classList.toggle('active',op==='primes');render();}window.changeOp=changeOp;
function render(){const data=sizes.map(p=>({name:p,...groups(p)}));const complete=data.filter(d=>d.best(1));document.querySelector('#cards').innerHTML=data.map(d=>{const b=d.result.filter(g=>isFinite(g.time)).sort((a,b)=>a.time-b.time)[0];return `<div class="card"><div class="kpi-label">Carga ${labels[d.name]} · N ${d.all.length?integer(d.all[0].N):'—'}</div><div class="kpi-val">${b?ms(b.time):'—'}</div><div class="kpi-sub">${b?`${b.w} Worker(s) · ${b.t.text}`:'Sem resultado válido'}</div></div>`;}).join('');
let html='';for(const d of data){const bests=[d.best(1),d.best(2),d.best(4)];const mx=Math.max(.000001,...bests.filter(Boolean).map(b=>b.time));html+=`<section class="card panel"><div class="panelhead"><h2>Carga ${labels[d.name]} · N = ${d.all.length?integer(d.all[0].N):'—'}</h2><small>Menor tempo = melhor desempenho</small></div><p class="desc">Melhor estratégia para cada quantidade de Workers.</p>`;bests.forEach((b,i)=>{const w=[1,2,4][i];html+=`<div class="chart-row"><div><strong>${w} Worker${w>1?'s':''}</strong><small>${b?b.t.text:'Sem dados'}</small></div><div class="track"><div class="fill" style="width:${b?Math.max(1,100*b.time/mx):0}%;background:${b?b.t.color:'#ccc'}"></div></div><div class="number">${b?ms(b.time):'—'}</div></div>`;});
let ref=d.baseline?.time;let dist=bests.filter((b,i)=>i>0&&b).sort((a,b)=>a.time-b.time)[0];let speed=dist&&isFinite(ref)?ref/dist.time:NaN;html+=`<p class="note">Referência: ${ms(ref)}. Melhor execução distribuída: ${dist?ms(dist.time):'—'}. ${isFinite(speed)?'Aceleração distribuída: '+fmt(speed)+'×.':''}</p></section>`;}document.querySelector('#charts').innerHTML=html;
document.querySelector('#table').innerHTML=data.map(d=>{const b=d.result.filter(g=>isFinite(g.time)).sort((a,b)=>a.time-b.time)[0];return `<tr><td><strong>${labels[d.name]}</strong></td><td>${d.all.length?integer(d.all[0].N):'—'}</td><td>${d.best(1)?ms(d.best(1).time):'—'}</td><td>${d.best(2)?ms(d.best(2).time):'—'}</td><td>${d.best(4)?ms(d.best(4).time):'—'}</td><td>${b?b.t.text+' / '+b.w+' Worker(s)':'—'}</td><td><span class="pill">${d.all.filter(r=>r.status==='OK').length}/${d.all.length}</span></td></tr>`;}).join('');
const wins=data.filter(d=>{const a=d.best(1),b=[d.best(2),d.best(4)].filter(Boolean).sort((x,y)=>x.time-y.time)[0];return a&&b&&b.time<a.time;});document.querySelector('#insight').textContent= wins.length?`Nesta medição, uma configuração distribuída superou o melhor cenário de 1 Worker em ${wins.length} de ${data.length} cargas. Compare a redução do tempo real de execução antes de tirar conclusões sobre escalabilidade.`:'Nas cargas medidas até agora, a melhor configuração distribuída não superou a melhor configuração com um Worker. O overhead de rede, escalonamento e sincronização pode estar superando o ganho de processamento. Isso é um resultado experimental válido.';
}render();
</script></body></html>
""";
    static void generate(Path csv,Path html) throws IOException {
        String data=Base64.getEncoder().encodeToString(Files.readAllBytes(csv));
        Files.writeString(html,TEMPLATE.replace("__DADOS__","parseB64('"+data+"')"),StandardCharsets.UTF_8);
    }
}
