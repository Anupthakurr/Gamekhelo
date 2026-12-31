/* DuelArena. Stateless rules over serializable positions. Coordinates are row-major
   from the top left. A trusted caller supplies dice separately from player actions.
   Public entry points are create, actions, apply and bot. */
const Arena = (() => {
  const games = ['grid','chess','ludo','checkers','boxes','snakes'];
  const jumps = {3:22,8:30,25:46,40:59,52:72,69:90,80:99,19:2,36:17,48:29,64:45,88:67,97:75};
  const dirs = [[1,0],[0,1],[1,1],[1,-1]],diag=[[1,1],[1,-1],[-1,1],[-1,-1]];
  const straight=[[1,0],[0,1],[-1,0],[0,-1]],allDirs=straight.concat(diag);
  const knights=[[1,2],[2,1],[-1,2],[-2,1],[1,-2],[2,-1],[-1,-2],[-2,-1]];
  const xy=(x,y,n=8)=>x>=0&&y>=0&&x<n&&y<n?y*n+x:-1;
  const step=(i,dx,dy,n=8)=>xy(i%n+dx,Math.floor(i/n)+dy,n);
  const owner=v=>v>0?0:v<0?1:-1;
  const sign=p=>p===0?1:-1;
  const blank=n=>Array(n).fill(0);
  function create(id) {
    if(!games.includes(id)) throw new Error('Unknown game');
    const s={id,v:1,ply:0,turn:0,result:null,reason:'',last:null};
    switch(id){
      case 'grid': s.b=blank(49);break;
      case 'boxes': s.b=blank(40);s.claim=blank(16);s.score=[0,0];break;
      case 'ludo': s.b=Array(8).fill(-1);s.die=0;s.sixes=0;break;
      case 'snakes': s.b=[0,0];break;
      case 'checkers':
        s.b=blank(64);s.chain=-1;
        for(let i=0;i<64;i++)if((i%8+(i>>3))%2===1)s.b[i]=i<24?-1:i>=40?1:0;
        break;
      case 'chess':
        const row=[4,2,3,5,6,3,2,4];
        s.b=[...row.map(a=>-a),...Array(8).fill(-1),...blank(32),...Array(8).fill(1),...row];
        s.rights=15;s.ep=-1;break;
    }
    if(id==='checkers'||id==='chess'){s.quiet=0;s.hist=[key(s)]}
    return s;
  }
  function end(s,p,why){s.result=p;s.reason=why}
  function line(s,i,p) {
    for(const [dx,dy] of dirs){
      const seq=[i];
      for(const d of [-1,1]){
        for(let j=step(i,d*dx,d*dy,7);j>=0&&s.b[j]===p+1;j=step(j,d*dx,d*dy,7)){
          if(d<0)seq.unshift(j);else seq.push(j)
        }
      }
      if(seq.length>=5)return seq;
    }
    return null;
  }
  function edges(i){
    const x=i%4,y=i>>2;return [i,i+4,20+y*5+x,21+y*5+x];
  }
  function checkers(s) {
    let quiet=[],hits=[];
    for(let i=0;i<64;i++){
      const v=s.b[i];if(owner(v)!==s.turn||(s.chain>=0&&s.chain!==i))continue;
      for(const [x,y] of diag){
        if(Math.abs(v)===1&&y!==-Math.sign(v))continue;
        const j=step(i,x,y);if(j<0)continue;
        if(!s.b[j])quiet.push({from:i,to:j});
        else if(owner(s.b[j])===1-s.turn){
          const k=step(j,x,y);if(k>=0&&!s.b[k])hits.push({from:i,to:k,capture:j})
        }
      }
    }
    return hits.length||s.chain>=0?hits:quiet;
  }
  // Chess piece types: pawn 1, knight 2, bishop 3, rook 4, queen 5, king 6.
  function attacked(b,i,by) {
    const z=sign(by);
    for(const dx of [-1,1])if(b[step(i,dx,z)]===z)return true;
    for(const [x,y] of knights)if(b[step(i,x,y)]===z*2)return true;
    for(let d=0;d<8;d++){
      const [dx,dy]=allDirs[d];
      for(let j=step(i,dx,dy),n=1;j>=0;j=step(j,dx,dy),n++){
        const v=b[j]*z;if(!v)continue;
        if(v===5||v===(d<4?4:3)||(n===1&&v===6))return true;
        break;
      }
    }
    return false;
  }
  function check(s,p=s.turn){return attacked(s.b,s.b.indexOf(6*sign(p)),1-p)}
  function chessBoard(b,m){
    const a=b.slice();const v=b[m.from];
    a[m.to]=m.promote?Math.sign(v)*m.promote:v;a[m.from]=0;
    if(m.ep!=null)a[m.ep]=0;
    if(m.rook!=null){a[(m.to+m.from)/2]=a[m.rook];a[m.rook]=0}
    return a;
  }
  function chess(s){
    const b=s.b,p=s.turn,z=sign(p),op=1-p,ki=b.indexOf(6*z),ms=[];
    for(let i=0;i<64;i++){
      if(owner(b[i])!==p)continue;
      const type=Math.abs(b[i]);
      function add(j,extra={}){
        if(j<0||owner(b[j])===p||Math.abs(b[j])===6)return;
        const m={from:i,to:j,...extra};
        if(attacked(chessBoard(b,m),type===6?j:ki,op))return;
        if(type===1&&(j<8||j>=56))for(const promote of [5,4,3,2])ms.push({...m,promote});
        else ms.push(m);
      }
      if(type===1){
        const j=step(i,0,-z);
        if(j>=0&&!b[j]){
          add(j);if((i>>3)===(p===0?6:1)&&!b[j-8*z])add(j-8*z);
        }
        for(const dx of [-1,1]){
          const h=step(i,dx,-z);if(h<0)continue;
          if(owner(b[h])===op)add(h);
          else if(h===s.ep&&b[h+8*z]===-z)add(h,{ep:h+8*z});
        }
      }else if(type===2){for(const [x,y] of knights)add(step(i,x,y))}
      else if(type===6){
        for(const [x,y] of allDirs)add(step(i,x,y));
        if(i===(p===0?60:4)&&!attacked(b,i,op)){
          for(const d of [-1,1]){
            const rook=i+(d===1?3:-4),mask=(p===0?1:4)*(d===1?1:2);
            if(!(s.rights&mask)||b[rook]!==4*z||b[i+d]||b[i+2*d]||(d===-1&&b[i-3]))continue;
            if(!attacked(chessBoard(b,{from:i,to:i+d}),i+d,op))add(i+d*2,{rook})
          }
        }
      }else{
        for(const [x,y] of type===3?diag:type===4?straight:allDirs){
          for(let j=step(i,x,y);j>=0;j=step(j,x,y)){add(j);if(b[j])break}
        }
      }
    }
    return ms;
  }
  function dead(b){
    const ids=b.map((x,i)=>x&&Math.abs(x)!==6?i:-1).filter(i=>i>=0);
    if(ids.length===1)return [2,3].includes(Math.abs(b[ids[0]]));
    return ids.every(i=>Math.abs(b[i])===3)&&new Set(ids.map(i=>((i>>3)+i)%2)).size<=1;
  }
  function key(s){
    const ep=s.id==='chess'&&s.ep>=0&&chess(s).some(m=>m.ep!=null)?s.ep:-1;
    return [s.b.join(','),s.turn,s.rights||0,ep].join('|')
  }
  function chessStep(s,m){
    const v=s.b[m.from],capture=s.b[m.to],p=s.turn;
    s.b=chessBoard(s.b,m);
    if(Math.abs(v)===6)s.rights&=p?3:12;
    const castle={63:1,56:2,7:4,0:8};
    s.rights&=~((castle[m.from]||0)|(castle[m.to]||0));
    s.ep=Math.abs(v)===1&&Math.abs(m.to-m.from)===16?(m.to+m.from)/2:-1;
    s.quiet=capture||Math.abs(v)===1?0:s.quiet+1;
    s.turn=1-p;
  }
  function judge(s) {
    const isChess=s.id==='chess';
    if(s.quiet===0)s.hist=[];
    const k=key(s);s.hist.push(k);
    if(!actions(s).length){
      if(!isChess)end(s,1-s.turn,'No moves left');
      else if(check(s))end(s,1-s.turn,'Checkmate');
      else end(s,2,'Stalemate');
    }else if(isChess&&dead(s.b))end(s,2,'Insufficient material');
    else if(s.hist.filter(a=>a===k).length>=3)end(s,2,'Threefold repetition');
    else if(s.quiet>=(isChess?100:80))end(s,2,isChess?'50-move rule':'40 quiet moves');
  }
  // Ludo has 51 public positions, five private track cells and a goal at 56.
  function track(i,v){return v>=0&&v<=50?(v+(i<4?0:26))%52:-1}
  const safe=[0,8,13,21,26,34,39,47];
  function victims(s,i,to){
    const cell=track(i,to);
    if(cell===-1||safe.includes(cell))return [];
    return s.b.map((x,j)=>(i<4)!==(j<4)&&track(j,x)===cell?j:-1).filter(j=>j>=0)
  }
  function actions(s){
    if(s.result!==null)return [];
    switch(s.id){
      case 'grid':case 'boxes': return s.b.flatMap((n,i)=>n?[]:[{to:i}]);
      case 'chess':return chess(s);
      case 'checkers':return checkers(s);
      case 'snakes':return [{roll:true}];
      case 'ludo':
        if(!s.die)return [{roll:true}];
        return s.b.flatMap((v,i)=>{
          if(Math.floor(i/4)!==s.turn||(v===-1&&s.die!==6))return [];
          const to=v===-1?0:v+s.die;
          return to<=56?[{token:i,to}]:[];
        });
      default:throw new Error('Unknown game');
    }
  }
  function find(s,requested){
    if(!requested||typeof requested!=='object'||Array.isArray(requested))return;
    return actions(s).find(a=>Object.keys(a).length===Object.keys(requested).length&&
      Object.entries(a).every(([k,v])=>Object.hasOwn(requested,k)&&requested[k]===v));
  }
  function apply(state,requested,die){
    const m=find(state,requested);
    if(!m)throw new Error('Illegal action');
    if(m.roll?(!Number.isInteger(die)||die<1||die>6):(die!==undefined))throw new Error('Invalid die');
    const s=JSON.parse(JSON.stringify(state)),p=s.turn;
    s.last={...m};s.ply++;
    if(m.roll)s.last.die=die;
    switch(s.id){
      case 'grid':
        s.b[m.to]=p+1;s.line=line(s,m.to,p);
        if(s.line)end(s,p,'Five in a row');else if(!s.b.includes(0))end(s,2,'Full board');
        s.turn=1-p;break;
      case 'boxes':{
        s.b[m.to]=p+1;let got=0;
        for(let i=0;i<16;i++)if(!s.claim[i]&&edges(i).every(k=>s.b[k])){
          s.claim[i]=p+1;s.score[p]++;got++;
        }
        s.last.got=got;if(!got)s.turn=1-p;
        if(s.score[0]+s.score[1]===16)end(s,s.score[0]===8?2:s.score[0]>8?0:1,s.score.join(' – ')+' boxes');
        break;
      }
      case 'snakes':{
        const dest=s.b[p]+die;
        if(dest<=100)s.b[p]=jumps[dest]||dest;
        s.last.landed=dest;
        if(s.b[p]===100)end(s,p,'Reached 100');
        s.turn=1-p;break;
      }
      case 'ludo':{
        if(m.roll){
          s.sixes=die===6?s.sixes+1:0;s.die=die;
          if(s.sixes===3||actions(s).length===0){
            s.last.skip=s.sixes===3?'Third six':'No legal move';
            if(die!==6||s.sixes===3){s.turn=1-p;s.sixes=0}
            s.die=0
          }
        }else{
          s.last.die=s.die;
          const caught=victims(s,m.token,m.to);
          for(const j of caught)s.b[j]=-1;
          s.last.caught=caught;s.b[m.token]=m.to;
          if(s.b.slice(p*4,p*4+4).every(x=>x===56))end(s,p,'Four home');
          if(!caught.length&&s.die!==6){s.turn=1-p;s.sixes=0}
          s.die=0;
        }
        break;
      }
      case 'checkers':{
        let v=s.b[m.from];s.b[m.from]=0;
        const crown=Math.abs(v)===1&&(m.to<8||m.to>=56);
        if(crown)v*=2;s.b[m.to]=v;
        if(m.capture!=null)s.b[m.capture]=0;
        s.quiet=m.capture!=null||Math.abs(v)===1||crown?0:s.quiet+1;
        s.chain=m.to;
        if(m.capture!=null&&!crown&&checkers(s).length)break;
        s.chain=-1;s.turn=1-p;judge(s);break;
      }
      case 'chess':chessStep(s,m);judge(s);break;
    }
    return s;
  }
  const material=[0,100,310,330,510,900,20000];
  function score(s,m){
    switch(s.id){
      case 'grid':{
        let val=0;
        for(const p of [s.turn,1-s.turn]){
          const seq=line(s,m.to,p);if(seq)return p===s.turn?1e7:1e6;
          for(const [dx,dy] of dirs)for(let start=-4;start<=0;start++){
            let count=0;
            for(let j=start;j<start+5;j++){
              const offset=step(m.to,j*dx,j*dy,7);
              if(offset<0||s.b[offset]===2-p){count=-1;break}
              if(s.b[offset]===p+1)count++;
            }
            if(count>=0)val+=Math.pow(11,count)*(p===s.turn?1.25:1);
          }
        }
        return val;
      }
      case 'boxes':{
        let sc=0;
        for(let i=0;i<16;i++){let e=edges(i);if(!e.includes(m.to))continue;
          let n=e.filter(j=>s.b[j]).length;sc+=n===3?20:n===2?-5:0}
        return sc;
      }
      case 'ludo':return (m.to===56?500:0)+victims(s,m.token,m.to).length*100+(s.b[m.token]===-1?45:0)+(safe.includes(track(m.token,m.to))?25:0)+m.to*.1;
      case 'checkers':{
        const q=apply(s,m);if(q.result===s.turn)return 500;
        const threat=actions(q).some(a=>a.capture!=null);
        return (m.capture!=null?40:0)+(Math.abs(s.b[m.from])===1&&Math.abs(q.b[m.to])===2?30:0)+(threat?(q.turn===s.turn?32:-22):0)-Math.abs((m.to%8)-3.5);
      }
      case 'chess':{
        const n={...s};chessStep(n,m);const replies=chess(n),givesCheck=check(n);
        if(!replies.length)return givesCheck?1e6:-50;
        const risk=Math.max(0,...replies.map(a=>material[Math.abs(n.b[a.to])]+(a.ep!=null?100:0)));
        return material[Math.abs(s.b[m.to])]+(m.ep!=null?100:0)+(m.promote?material[m.promote]-100:0)
          + (givesCheck?25:0)+(m.rook!=null?35:0)-risk-2*(Math.abs(m.to%8-3.5)+Math.abs((m.to>>3)-3.5));
      }
      default:return 0;
    }
  }
  function bot(s,random=Math.random){
    const list=actions(s);if(list.length<=1)return list[0];
    let best,high=-Infinity;
    for(const m of list){const value=score(s,m)+random()*.45;if(value>high){best=m;high=value}}
    return best;
  }
  return {games,create,actions,apply,bot,track,safe,jumps,edges,check};
})();
export default Arena;
