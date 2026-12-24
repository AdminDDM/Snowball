import socket,struct,threading,time,uuid,hashlib,subprocess,pathlib,sys,collections,traceback,zlib,json,zipfile,signal,re
ROOT=pathlib.Path(__file__).parent.resolve()
V=sys.argv[1]; P=int(sys.argv[2]); D=ROOT/'paper'/V
jar=D/'versions'/V/('paper-'+V+'.jar')
with zipfile.ZipFile(jar) as z:PROTOCOL=json.loads(z.read('version.json'))['protocol_version']
T={};N={}
for state,f in [('login','login.LoginProtocols'),('config','configuration.ConfigurationProtocols'),('game','game.GameProtocols')]:
 fn=D/(f+'.types')
 if not fn.exists():
  raw=subprocess.check_output([str(ROOT/'jdk25/bin/javap'),'-p','-c','-classpath',str(jar),'net.minecraft.network.protocol.'+f],text=True)
  fn.write_text('\n'.join(re.findall(r'// Field [^\n]*?PacketTypes\.((?:CLIENTBOUND|SERVERBOUND)_[A-Z0-9_]+):',raw)))
 for direction in ('CLIENTBOUND','SERVERBOUND'):
  names=[x[len(direction)+1:] for x in fn.read_text().splitlines() if x.startswith(direction+'_')];T[state,direction]={n:i for i,n in enumerate(names)};N[state,direction]=names
def vi(n):
 n=n&0xffffffff;a=bytearray()
 while n>127:a.append((n&127)|128);n>>=7
 a.append(n);return bytes(a)
def rv(b,i=0):
 n=0
 for j in range(5):
  x=b[i+j];n|=(x&127)<<(7*j)
  if x<128:return n,i+j+1
 raise ValueError('varint too long')
def st(s):b=s.encode();return vi(len(b))+b
def uid(name):return uuid.UUID(bytes=hashlib.md5(('OfflinePlayer:'+name).encode()).digest(),version=3)
class Client:
 def __init__(self,name):
  self.name=name;self.state='login';self.s=socket.create_connection(('127.0.0.1',P),timeout=10);self.s.settimeout(None);self.lock=threading.Lock();self.joined=threading.Event();self.dead=False;self.compression=None;self.entity=None;self.error=None;self.counts=collections.Counter()
  self.raw(0,vi(PROTOCOL)+st('127.0.0.1')+struct.pack('>H',P)+vi(2));self.send('HELLO',st(name)+uid(name).bytes);self.thread=threading.Thread(target=self.read,daemon=True);self.thread.start()
 def raw(self,id,payload):
  b=vi(id)+payload
  if self.compression is not None:b=vi(0)+b if len(b)<self.compression else vi(len(b))+zlib.compress(b)
  with self.lock:self.s.sendall(vi(len(b))+b)
 def send(self,name,b=b''):self.raw(T[self.state,'SERVERBOUND'][name],b)
 def custom(self,ch,b=b''):self.send('CUSTOM_PAYLOAD',st(ch)+b)
 def readN(self,n):
  b=bytearray()
  while len(b)<n:
   x=self.s.recv(n-len(b))
   if not x:raise EOFError()
   b.extend(x)
  return bytes(b)
 def read(self):
  try:
   while not self.dead:
    l=0
    for j in range(5):
     x=self.readN(1)[0];l|=(x&127)<<(7*j)
     if x<128:break
    b=self.readN(l)
    if self.compression is not None:
     size,i=rv(b);b=zlib.decompress(b[i:]) if size else b[i:]
    id,i=rv(b);p=b[i:];n=N[self.state,'CLIENTBOUND'][id]
    self.counts[n]+=1
    if n in ('SETUP_COMPRESSION','LOGIN_COMPRESSION'):self.compression=rv(p)[0]
    elif n=='APPLY_OPTIONS':self.send('OPTIONS_APPLIED')
    elif n in ('LOGIN_FINISHED','GAME_PROFILE'):
     self.send('LOGIN_ACKNOWLEDGED');self.state='config'
     self.send('CLIENT_INFORMATION',st('en_us')+bytes([3,0,1,127,1,0,1]+([0] if PROTOCOL>=768 else [])));self.custom('minecraft:brand',st('vanilla'))
    elif n=='SELECT_KNOWN_PACKS':self.send('SELECT_KNOWN_PACKS',b'\x00')
    elif n=='FINISH_CONFIGURATION':self.send('FINISH_CONFIGURATION');self.state='game'
    elif n=='KEEP_ALIVE':self.send('KEEP_ALIVE',p)
    elif n=='PING':self.send('PONG',p)
    elif n=='LOGIN':self.entity=struct.unpack('>i',p[:4])[0]
    elif n=='PLAYER_POSITION':
     if PROTOCOL<=767:
      x,y,z,yaw,pitch=struct.unpack('>3d2f',p[:32]);tid,_=rv(p,33)
     else:
      tid,i=rv(p);x,y,z,dx,dy,dz,yaw,pitch=struct.unpack('>6d2f',p[i:i+56])
     data=vi(tid)
     if PROTOCOL>=777:data+=struct.pack('>3d2f',x,y,z,yaw,pitch)
     self.send('ACCEPT_TELEPORTATION',data)
     if not self.joined.is_set():
      if 'PLAYER_LOADED' in T['game','SERVERBOUND']:self.send('PLAYER_LOADED')
      self.joined.set();print('JOIN',V,self.name,self.entity,flush=True)
    elif n=='CHUNK_BATCH_FINISHED':self.send('CHUNK_BATCH_RECEIVED',struct.pack('>f',20))
    elif 'DISCONNECT' in n:raise RuntimeError('disconnect '+repr(p[:500]))
  except Exception as e:
   if not self.dead:self.error=e;print('CLIENT ERROR',self.name,self.state,repr(e),flush=True)
   self.joined.set()
 def close(self):
  self.dead=True
  try:self.s.shutdown(socket.SHUT_RDWR);self.s.close()
  except:pass
  self.thread.join(1)
  print(self.name,'PACKETS', {k:n for k,n in self.counts.items() if any(s in k for s in ['ENTITY','PARTICLE','SOUND','TELEPORT'])},flush=True)
clients=[]
def done(*args):
 for c in clients:c.close()
 sys.exit(0)
signal.signal(signal.SIGTERM,done);signal.signal(signal.SIGINT,done)
for name in ['SnowActor','SnowTarget']:clients.append(Client(name))
for c in clients:
 if not c.joined.wait(35) or c.error:raise RuntimeError((c.name,c.error))
while True:
 if any(c.error for c in clients):raise RuntimeError([c.error for c in clients])
 time.sleep(1)
