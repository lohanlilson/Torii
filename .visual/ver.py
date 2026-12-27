import subprocess,time,sqlite3,re,os,sys,xml.etree.ElementTree as E
PK='com.lohanlilson.lectio.dev'; OUT='prints'; os.makedirs(OUT,exist_ok=True)
def sh(*a,**k): return subprocess.run(['adb',*a],capture_output=True,text=True,**k).stdout
def root(c): return sh('shell',c)
n=[0]
def shot(name):
    time.sleep(1.5); n[0]+=1
    open(f'{OUT}/{n[0]:02d}-{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); print('print',name,flush=True)
def nodes():
    sh('shell','uiautomator','dump','/sdcard/u.xml'); x=sh('shell','cat','/sdcard/u.xml')
    try: return list(E.fromstring(x[x.index('<?xml'):]).iter('node'))
    except Exception as e: print('dump',e); return []
def tap(t,last=False,wait=2.5):
    ns=[k for k in nodes() if t.lower() in (k.get('text','')+'|'+k.get('content-desc','')).lower()]
    if not ns: print('NAO ACHEI',t,flush=True); return False
    b=list(map(int,re.findall(r'\d+',(ns[-1] if last else ns[0]).get('bounds')))); sh('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(wait); return True
back=lambda:(sh('shell','input','keyevent','4'),time.sleep(1.5))
def up(d=1200): sh('shell','input','swipe','500','1800','500',str(1800-d),'400'); time.sleep(1.5)
start=lambda:(sh('shell','monkey','-p',PK,'-c','android.intent.category.LAUNCHER','1'),time.sleep(14))
print(sh('root')); time.sleep(3); sh('wait-for-device')
root('setprop persist.sys.locale pt-BR; stop; sleep 2; start'); time.sleep(8); sh('wait-for-device')
for _ in range(60):
    if 'stopped' in sh('shell','getprop','init.svc.bootanim'): break
    time.sleep(2)
time.sleep(15); sh('root'); time.sleep(2); sh('shell','input','keyevent','82'); print(sh('shell','getprop','persist.sys.locale'))
start(); shot('boas-vindas'); (tap('Próximo') or tap('Avançar') or tap('Next')); shot('boas-vindas-2'); tap('Concluir') or tap('Começar') or tap('Finalizar') or tap('Iniciar') or tap('Get started'); time.sleep(5); shot('estante-vazia')
sh('shell','am','force-stop',PK)
D=f'/data/data/{PK}/'; own=root(f'stat -c %U {D}').strip(); print('dono',own)
print(root(f'ls {D}databases {D}shared_prefs'))
for s in ('','-wal','-shm'): sh('pull',f'{D}databases/tachiyomi.db{s}',f'db{s}')
c=sqlite3.connect('db'); now=int(time.time()*1000); H=3600000
T=[('lamina','Lâmina do Norte',226,13),('raposa','A Raposa Paga e o Mercador de Memórias',60,2),('neon','Bairro 404',90,0),('jardim','Jardim de Cinzas',40,9),('torre','Torre Sem Topo',112,0),('olho','O Último Oráculo',16,4),('neve','Lobo de Inverno',24,0),('mare','Maré Alta',41,1)]
root(f'mkdir -p {D}files/capas'); subprocess.run(['adb','push','.visual/capas/.',D+'files/capas/'])
cid=c.execute('select id,name from category').fetchall(); print(cid)
cats=[i for i,_ in cid if i>0]
if not cats:
    c.execute("insert into category values(1,'Lendo',0,0)"); c.execute("insert into category values(2,'Concluídos',1,0)"); cats=[1,2]
k=0
for i,(a,t,q,new) in enumerate(T,1):
    c.execute('insert into manga values(?,?,?,?,?,?,?,?,?,?,0,?,?,?,0,0,?,?,7,?,1)',(i,99,'/'+a,t,'Yuki Hara','Yuki Hara','Expulso do próprio clã, um espadachim atravessa as montanhas atrás da única lâmina que ninguém conseguiu empunhar.','Ação, Fantasia, Drama',2 if a=='torre' else 1,f'file://{D}files/capas/{a}.jpg',b'{}',now-90*24*H,'',now-i*H,now+3*24*H,now))
    c.execute('insert or ignore into manga_category values(?,?)',(i,cats[1] if a in('torre','neve') and len(cats)>1 else cats[0]))
    for j in range(max(1,q-30),q+1):
        k+=1; f=now-(q-j)*9*H-i*H if j>q-14 else now-100*24*H
        c.execute('insert into chapter values(?,?,?,?,?,?,?,?,?,?,0,0,?)',(k,i,f'/{a}/{j}',f'Capítulo {j}'+(' - A ponte quebrada' if j%5==0 else ''),None,j,now-(q-j)*3*24*H,q-j,b'{}',int(j<=q-new),f))
        if j==q-new: c.execute('insert into history values(?,?,?,?,?)',(i,i,k,now-i*5*H,900000))
c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.execute('pragma journal_mode=delete'); c.close()
root(f'rm -f {D}databases/tachiyomi.db*'); sh('push','db',D+'databases/tachiyomi.db')
norm=lambda s:re.sub(r'[^a-z0-9]+',' ',__import__('unicodedata').normalize('NFD',s.lower()).encode('ascii','ignore').decode()).strip()
open('r.xml','w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>"+''.join(f'<string name="{norm(t)}">{8.9-i*.2:.1f}|AniList|{now}</string>' for i,(_,t,*_r) in enumerate(T))+'</map>')
sh('push','r.xml',D+'shared_prefs/torii_ratings_v5.xml'); root(f'chown -R {own}:{own} {D}databases {D}files {D}shared_prefs; restorecon -R {D}')
start(); shot('estante'); up(500); shot('estante-rolada')
tap('Concluídos'); shot('estante-concluidos'); tap('Lendo')
tap('Lâmina do Norte'); time.sleep(4); shot('obra'); up(); shot('obra-capitulos'); back()
tap('Atualizações',True); shot('atualizacoes'); tap('Navegar',True); time.sleep(12); shot('para-voce'); up(700); shot('para-voce-2'); tap('Mais avaliados'); time.sleep(6); shot('mais-avaliados'); tap('Fontes'); shot('fontes'); tap('Extensões'); time.sleep(4); shot('extensoes')
tap('Você',True); shot('voce'); tap('Estatísticas'); shot('estatisticas'); up(900); shot('estatisticas-2'); back(); tap('Histórico'); shot('historico'); back(); tap('Categorias'); shot('categorias'); back(); tap('downloads'); shot('downloads'); back()
tap('Lohan') or tap('Perfil') or sh('shell','input','tap','500','300'); time.sleep(2); shot('perfil'); back()
tap('Configurações'); shot('config'); tap('Leitor'); shot('config-leitor'); back(); tap('Aparência'); shot('aparencia'); back(); up(); tap('Sobre'); shot('sobre'); back(); back()
sh('shell','cmd','uimode','night','yes' if 'night mode: no' in sh('shell','cmd','uimode','night').lower() else 'no'); time.sleep(4); start()
shot('outro-tema-voce'); tap('Estante',True); shot('outro-tema-estante'); tap('Lâmina do Norte'); time.sleep(3); shot('outro-tema-obra')
print(sh('logcat','-d','-b','crash')[-6000:])
