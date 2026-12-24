"""Author original metre-scale glTF assets for Range 30. Python 3.11 + numpy, pillow, mapbox-earcut."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import numpy as np, mapbox_earcut as ear, struct, json, math, io
from math import sin, cos, pi
OUT=Path(__file__).resolve().parents[1]/'app/src/main/assets'
rng=np.random.default_rng(30)
def font(size,face='impact'):
    return ImageFont.truetype('C:/Windows/Fonts/'+face+('.ttc' if face.startswith('msyh') else '.ttf'),size)
def paint(size,base,spread=0):
    w,h=size; y,x=np.mgrid[:h,:w].astype('f')
    x/=w; y/=h
    a=np.ones((h,w,3),'f')*base
    a+=rng.normal(0,spread,size=(h,w,1))
    return a,x,y
def rgb(a):return Image.fromarray(np.clip(a,0,255).astype('uint8'))
def label(d,pos,txt,n,c,f='impact'):d.text(pos,txt,font=font(n,f),fill=c,anchor='mm')
def hexcol(c):return [v/255 for v in bytes.fromhex(c)]
def rot(i,t):
    a=np.eye(3); u,v=(i+1)%3,(i+2)%3
    a[u,u]=a[v,v]=cos(t);a[u,v]=-sin(t);a[v,u]=sin(t)
    return a
def normalize(v):return v/(np.linalg.norm(v) or 1)
I=np.eye(3)
class Model:
    def __init__(self):
        self.b=bytearray()
        self.groups={}; self.mats={}; self.names=[]
        self.g=dict(asset=dict(version="2.0",generator="QD30 Range Workshop"),scene=0,scenes=[dict(nodes=[0])],
            nodes=[dict(mesh=0)],meshes=[dict(primitives=[])],materials=[],textures=[],images=[],bufferViews=[],accessors=[])
    def add(self,k,o):
        self.g[k].append(o); return len(self.g[k])-1
    def data(self,b):
        p=len(self.b);self.b+=b;self.b+=b'\0'*(-len(b)%4)
        return self.add('bufferViews',dict(buffer=0,byteOffset=p,byteLength=len(b)))
    def acc(self,a,typ):
        a=np.asarray(a,dtype='<f4')
        o=dict(bufferView=self.data(a.tobytes()),componentType=5126,count=len(a),type=typ)
        if typ=='VEC3':o.update(min=a.min(axis=0).tolist(),max=a.max(axis=0).tolist())
        return self.add('accessors',o)
    def mat(self,name,color='ffffff',pic=None,metal=0,rough=.8,unlit=True,alpha=1):
        p=dict(baseColorFactor=hexcol(color)+[alpha],metallicFactor=metal,roughnessFactor=rough)
        if pic is not None:
            f=io.BytesIO();pic.save(f,format='PNG')
            i=self.add('images',dict(bufferView=self.data(f.getvalue()),mimeType='image/png'))
            p['baseColorTexture']=dict(index=self.add('textures',dict(source=i)))
        m=dict(name=name,pbrMetallicRoughness=p,doubleSided=True)
        if unlit:
            self.g['extensionsUsed']=['KHR_materials_unlit'];m['extensions']={'KHR_materials_unlit':{}}
        if alpha<1 or pic is not None and pic.mode=='RGBA':m['alphaMode']='BLEND'
        self.mats[name]=self.add('materials',m)
        return name
    def face(self,m,v,uv=None,idx=None):
        if m not in self.groups:self.groups[m]=[[],[],[]]
        verts,norm,coords=self.groups[m]
        v=np.array(v,dtype=float)
        if uv is None:uv=[[0,1],[1,1],[1,0],[0,0]][:len(v)]
        if idx is None:idx=[0,1,2] if len(v)==3 else [0,1,2,0,2,3]
        n=normalize(np.cross(v[1]-v[0],v[2]-v[0]))
        verts.extend(v[idx]); norm.extend([n]*len(idx));coords.extend(np.array(uv)[idx])
    def box(self,m,p,dim,R=I):
        for i in range(3):
            for k in (1,-1):
                a,b,c=R[:,i]*dim[i]*.5*k,R[:,(i+1)%3]*dim[(i+1)%3]*.5,R[:,(i+2)%3]*dim[(i+2)%3]*.5*k
                self.face(m,[p+a-b-c,p+a+b-c,p+a+b+c,p+a-b+c])
    def panel(self,m,p,w,h,R=I):
        a,b=R[:,0]*w*.5,R[:,1]*h*.5
        self.face(m,[p-a-b,p+a-b,p+a+b,p-a+b])
    def prism(self,m,p,xy,depth,R=I,front=None):
        a=np.array(xy,dtype='f')
        if np.sum(a[:,0]*np.roll(a[:,1],-1)-a[:,1]*np.roll(a[:,0],-1))<0:a=a[::-1].copy()
        idx=ear.triangulate_float32(a,np.array([len(a)],'uint32')).tolist()
        uv=(a-a.min(axis=0))/np.maximum(np.ptp(a,axis=0),.001);uv[:,1]=1-uv[:,1]
        v=np.c_[a,np.ones(len(a))*depth*.5]@R.T+p; b=v-R[:,2]*depth
        self.face(front or m,v,uv,idx);self.face(m,b,uv,idx[::-1])
        for j in range(len(a)):self.face(m,[b[j-1],b[j],v[j],v[j-1]])
    def cyl(self,m,p,r,d,R=I,n=18):
        self.prism(m,p,[(r*cos(i*2*pi/n),r*sin(i*2*pi/n)) for i in range(n)],d,R)
    def write(self,name):
        for m,(v,n,t) in self.groups.items():
            if m not in self.mats:self.mat(m,m)
            attr=dict(POSITION=self.acc(v,'VEC3'),NORMAL=self.acc(n,'VEC3'),TEXCOORD_0=self.acc(t,'VEC2'))
            self.g['meshes'][0]['primitives'].append(dict(material=self.mats[m],attributes=attr))
        self.g['buffers']=[dict(byteLength=len(self.b))]
        for k in ('textures','images'):
            if not self.g[k]:del self.g[k]
        s=json.dumps(self.g,separators=(',',':')).encode();s+=b' '*(-len(s)%4)
        out=struct.pack('<4sIII4s',b'glTF',2,len(s)+len(self.b)+28,len(s),b'JSON')+s+struct.pack('<I4s',len(self.b),b'BIN\0')+self.b
        (OUT/(name+'.glb')).write_bytes(out)
        print(name,len(out),sum(len(x[0]) for x in self.groups.values())//3)

def plate():
    model=Model()
    a,x,y=paint((512,824),[30,41,45],7)
    a+=((1-y)*18+np.cos(x*430)*2)[:,:,None]
    img=rgb(a); d=ImageDraw.Draw(img)
    pts=[(64,824),(0,760),(0,296),(104,208),(156,208),(156,48),(204,0)]
    pts+= [(512-x,y) for x,y in reversed(pts)]
    for wd,col in [(25,'#d4ded4'),(10,'#fb672c')]:d.line(pts+[pts[0]],fill=col,width=wd,joint='curve')
    # Pixel coordinates and radii match Plate.zoneAt in Match.kt.
    for cy,step,values,accent in ((115,19,(15,12,8,5),'#ffcf43'),(479,52,(10,6,4,2),'#ff642e')):
        for i in range(4,0,-1):
            r=step*i
            fill=(accent,'#693922' if step==52 else '#795422','#324551','#192931')[i-1]
            d.ellipse((256-r,cy-r,256+r,cy+r),outline='#eef5ea',width=2 if step==19 else 4,fill=fill)
            if i>1 and step==52:
                for side in [-1,1]:
                    label(d,(256+side*(r-26),cy-1),str(values[i-1]),29,'#f7f1d8')
        label(d,(256,cy-1),str(values[0]),22 if step==19 else 53,'#121d20')
    label(d,(256,739),'2   /   4   /   6   /   10',31,'#fcd0ab','bahnschrift')
    model.mat('face',pic=img)
    model.prism('859499',(0,0,-.019),[((x-256)/800,(424-y)/800) for x,y in pts],.038,front='face')
    model.box('222b30',(0,-.53,-.035),(.36,.06,.12))
    for i in [-1,1]:model.box('f47132',(i*.13,-.53,.03),(.022,.05,.01))
    model.write('plate')
    fallen=Model()
    fallen.prism('364147',(0,0,-.019),[((x-256)/800,(424-y)/800) for x,y in pts],.038,front='26323a')
    fallen.write('fallen')
    white=Model()
    white.prism('ffffff',(0,0,-.018),[((x-256)/800,(424-y)/800) for x,y in pts],.040)
    white.write('white')
    m=Model();m.box('11191b',(0,-.5,0),(.07,1,.068));m.box('444f51',(.03,-.5,.03),(.012,1,.014))
    m.box('222b30',(0,-.986,0),(.42,.028,.32));m.box('0d1518',(0,-.965,0),(.31,.022,.22))
    m.write('stand')
def hall():
    m=Model()
    orange='ff5316'; light='d6f9ff'; dark='070d12'; edge='233039'
    # Baked illumination, concrete aggregate, steel joints and calibration lines.
    a,x,y=paint((1536,1536),[34,45,50],5)
    a+=((np.cos(x*8*pi)*.5+.5)**6*(np.cos(y*10*pi)*.5+.5)**3*42+10*np.sin(y*6))[:,:,None]
    a+=rng.normal(0,3,size=(1536,1,1))
    im=rgb(a);d=ImageDraw.Draw(im)
    for i in range(0,1537,192):
        d.line((0,i,1536,i),fill='#12191c',width=3)
        d.line((i,0,i,1536),fill='#12191c',width=2)
        for j in range(0,1537,192):d.ellipse((i+6,j+6,i+11,j+11),fill='#172125')
    for i in range(4):
        c=192+384*i
        for k in [-1,1]:
            xx=c+175*k
            d.line((xx,20,xx,975),fill='#b7b9a6',width=3)
            for y in range(32,1000,24):
                d.line((xx,y,xx-k*(18 if y%96==32 else 9),y),fill='#adb6a4',width=3)
        label(d,(c,800),'0'+str(i+1),120,'#859296')
    for i in range(0,1536,35):
        d.polygon([(i,998),(i+16,998),(i+38,1020),(i+22,1020)],fill='#fd7224')
    d.line((0,1050,1536,1050),fill='#ff6920',width=6)
    m.panel(m.mat('floor',pic=im),(0,-1.65,-3.5),14,13,rot(0,-pi/2))
    m.panel('060d12',(0,3.35,-3.5),14,13,rot(0,pi/2))
    a,x,y=paint((256,128),[150,209,238])
    lamp=rgb(a).convert('RGBA')
    lamp.putalpha(Image.fromarray((np.exp(-4.8*(2*y-1)**2-5*(2*x-1)**4)*115).astype('uint8')))
    m.mat('haze',pic=lamp)
    a,x,y=paint((960,1024),[26,37,43],6)
    a+=np.exp(-((x-.5)**2/(.06+y*.2)+y*3))[:,:,None]*100
    a+=rng.normal(0,4,size=(1,960,1))
    im=rgb(a);d=ImageDraw.Draw(im)
    for j in range(80,1024,36):
        d.rectangle((0,j,960,j+7),fill='#0e1b21')
        d.line((0,j-2,960,j-2),fill='#42525a',width=2)
    d.rectangle((0,729,960,765),fill='#ce4d1f')
    m.mat('slats',pic=im)
    for i in range(4):
        x=(i-1.5)*3.5
        m.panel('slats',(x,.85,-10),3.5,5)
        m.box(dark,(x,2.21,-9.89),(1.42,1.03,.1))
        plate=Image.new('RGB',(400,294),'#1d2c31');d=ImageDraw.Draw(plate)
        label(d,(200,126),'0'+str(i+1),207,'#eff5e8')
        d.rectangle((30,259,370,272),fill='#ff692a')
        m.panel(m.mat('lane'+str(i),pic=plate),(x,2.21,-9.824),1.36,1)
        m.box(light,(x,3,-9.77),(2.15,.056,.14))
        m.panel('haze',(x,3,-9.48),3.45,1.24)
    for x in (-6.9,-3.5,0,3.5,6.9):
        m.box(dark,(x,.85,-9.77),(.27,5,.35))
        m.box(edge,(x,.85,-9.578),(.14,5,.04))
        m.box(orange,(x,.1,-9.546),(.044,2.5,.027))
    for side in (-1,1):
        for j in range(5):
            z=1.7-j*2.6
            m.panel('slats',(7*side,.85,z),2.6,5,rot(1,-side*pi/2))
            m.box(dark,(6.83*side,.85,z-1.24),(.29,5,.24))
            m.box(edge,(6.66*side,.85,z-1.24),(.058,5,.21))
            m.box(orange,(6.62*side,.5,z-1.24),(.04,2.9,.065))
            m.box(light,(6.86*side,2.52,z),(.14,.055,1.72))
        m.box(dark,(6.75*side,-1.28,-3.5),(.6,.74,13))
        m.box(orange,(6.43*side,-.95,-3.5),(.06,.058,13))
        # Steel firing booth, shoulders and observation windows.
        m.box(dark,(1.55*side,-.29,.27),(.14,2.71,2.45))
        m.box(edge,(1.55*side,-.22,-.95),(.19,2.84,.09))
        m.box(orange,(1.55*side,-.25,-1.01),(.115,2.78,.045))
        m.box(orange,(1.47*side,-.6,.27),(.03,.085,2.45))
    for j in range(10):
        z=2.6-j*1.29
        m.box('101b23',(0,3.14,z),(14,.42,.19))
        m.box(dark,(0,2.92,z),(14,.075,.27))
        for x in (-4.75,-1.42,1.42,4.75):
            m.box('1b272e',(x,2.90,z),(1.98,.086,.41))
            m.box(light,(x,2.84,z),(1.78,.044,.16))
            m.panel('haze',(x,2.80,z+.16),3.28,1.06,rot(0,-1.1))
    for x in (-5.9,-3,0,3,5.9):
        m.box(dark,(x,3.1,-3.5),(.18,.31,13))
        m.box('a84019',(x,2.827,-3.5),(.036,.044,13))
    m.panel('17272d',(0,.85,3),14,5,rot(1,pi))
    m.box('172026',(0,-1.28,-1.32),(3,.74,.46))
    m.box(edge,(0,-.875,-1.32),(3.18,.07,.52))
    a,x,y=paint((1536,256),[26,35,40],6)
    im=rgb(a+np.exp(-8*(2*y-1)**2)[:,:,None]*12)
    d=ImageDraw.Draw(im)
    for j in range(0,1536,12):
        d.line((j,0,j,24 if j%60 else 48),fill='#98a9ad',width=2)
    for j in range(405,515,18):
        for c in (j,1504-j):
            d.polygon([(c,118),(c+9,118),(c+26,80),(c+17,80)],fill='#f85e21')
    label(d,(768,100),'F I R I N G    L I N E      /      3 0   S E C',31,'#bcc6c2','bahnschrift')
    d.line((352,163,1184,163),fill='#72878a',width=2)
    m.panel(m.mat('bench',pic=im),(0,-.838,-1.32),3.18,.52,rot(0,-pi/2))
    m.box(orange,(0,-.87,-1.052),(3.12,.03,.014))
    for x in (-1.05,1.05):
        m.box(dark,(x,-.823,-1.32),(.58,.034,.39))
        for i in range(5):
            m.box(edge,(x-.224+i*.112,-.802,-1.32),(.097,.012,.375))
    m.write('hall')


def pistol():
    # QSZ-92 inspired exterior. Model authored in local millimetres, forward -Z.
    black='141a20'; steel='414d55';knurl='242c33'; shine='788891'
    def body():
        m=Model()
        for name,col,metal,rough in [('frame','545958',.09,.59),('grip','363c41',.06,.79),('slide','788795',.58,.32),('steel','a1b3c0',.67,.24),('rib','41494e',.5,.55)]:
            m.mat(name,col,metal=metal,rough=rough,unlit=False)
        return m
    def block(c,x,y,z,w,h,l,angle=0):m.box(c,np.array([x,y,z])*.001,np.array([w,h,l])*.001,rot(0,angle))
    def disc(c,x,y,z,r,l,side=False,n=20):m.cyl(c,np.array([x,y,z])*.001,r*.001,l*.001,rot(1,pi/2 if side else 0),n)
    def profile(c,pts,w,x=0):
        m.prism(c,(x*.001,0,0),[(-z*.001,y*.001) for z,y in pts],w*.001,rot(1,pi/2))
    m=body()
    profile('frame',[(49,49),(50,44),(33,33),(25,26),(41,-55),(33,-62),(-14,-60),(-25,13),(-31,20),(-32,31),(-107,31),(-117,38),(-117,49)],29)
    profile('grip',[(29,25),(43,-54),(37,-59),(-15,-58),(-26,12),(-21,28)],31)
    profile('frame',[(42,-55),(45,-64),(43,-67),(-17,-66),(-19,-59)],33)
    # Trigger guard follows a continuous open contour.
    profile('frame',[(-24,1),(-60,1),(-68,6),(-69,33),(-62,33),(-62,9),(-59,6),(-25,6)],15)
    profile('rib',[(-44,32),(-36,31),(-34,22),(-35,15),(-42,10),(-47,10),(-42,15),(-41,22)],9)
    profile('rib',[(25,49),(33,61),(43,62),(51,67),(54,61),(39,43)],10)
    for j in range(5):block('steel',0,64+j*.58,43+j*2,9,1.3,.73)
    for s in (-1,1):
        profile('frame',[(24,23),(38,-51),(-11,-50),(-20,15),(-17,23)],2.3,15.5*s)
        for k in range(17):
            y=16-k*3.8
            block('grip',16.8*s,y,7-.16*y,1.1,1.4,36)
        disc('rib',17*s,-12,7,10.8,1.6,True)
        disc(steel,18*s,-12,7,9.5,1.3,True)
        disc('grip',18.85*s,-12,7,8.6,.5,True)
        # Five-point grip emblem.
        profile('steel',[(7+sin(i*pi/5)*(7 if i%2==0 else 3),-12+cos(i*pi/5)*(7 if i%2==0 else 3)) for i in range(10)],.6,19.4*s)
        for z,y,r in ((-23,20,4.8),(27,39,4),(-17,40,3.3),(1,-42,3)):
            disc('rib',16*s,y,z,r+1.4,3,True);disc('steel',17*s,y,z,r,2.6,True)
        block('rib',17*s,41,-6,4,5,26)
        block('slide',17*s,46,24,5,4,19,-.1)
        for j in range(6):block(shine,19.6*s,46,17+j*2.5,.45,3,.75)
    for j in range(17):
        block('rib',0,17-j*3.8,29+j*.69,24,1.5,1.2,-.17)
    # Underbarrel laser and lens
    block('rib',0,27,-95,27,9,40)
    for j in range(4):block(steel,0,30,-80-j*9,30,3,3)
    disc('rib',0,17,-97,10,42);disc('slide',0,17,-117,10.6,7)
    disc(black,0,17,-121,7,2);disc('ff4627',0,17,-122,4,2)
    for s in (-1,1):disc('steel',s*14,26,-93,3,3,True)
    disc('steel',0,63,-92,8.1,84)
    disc(black,0,63,-134,6,1.4)
    m.write('frame')
    m=body()
    xy=[(-14,49),(14,49),(14,64),(10,72),(7,74),(-7,74),(-10,72),(-14,64)]
    m.prism('slide',(0,0,-.048),[(x*.001,y*.001) for x,y in xy],.166)
    block('rib',0,49,-47,29,1.8,166)
    block('rib',0,73.9,-47,12,1.1,165)
    for s in (-1,1):
        for j in range(11):
            z=31-j*3.35
            block('rib',14*s,57,z,1.4,15,2,-.22)
            block(shine,14.6*s,57,z+.96,.2,14,.42,-.22)
        block(shine,13.96*s,64,-47,.56,.66,165)
        block(steel,11*s,70.25,-47,.84,.54,165)
        block('rib',13.9*s,57,-48,.65,1.7,75)
        disc(black,s*14,55,30,2.3,1.2,True)
        block('rib',7*s,78,26,7,7.5,8)
        disc('ebf4d6',6.9*s,78,30.1,1.6,1)
        for j in range(4):block('grip',s*12,54+j*2,35.4,2,.9,.5)
    block('rib',0,74.8,26,22,3,10);block('rib',0,77.5,-121,4.6,7,7)
    disc('96ff9c',0,78,-117.1,1.6,.8)
    block('rib',0,59,35,17,16,1)
    disc(steel,0,60,36,5.6,1);disc(black,0,60,37,3,1)
    block('rib',4,74.1,-42,17,1.7,34)
    block('steel',4,75,-42,14,.95,30)
    block('steel',13,69,-42,1,11,30)
    mark=Image.new('RGB',(384,63),'#354149');d=ImageDraw.Draw(mark)
    label(d,(192,31),'Q S Z  -  9 2     /     9 × 1 9',27,'#c4cbcb','bahnschrift')
    m.panel(m.mat('stamp',pic=mark),(-.0141,.06,-.061),.043,.007,rot(1,-pi/2))
    m.write('slide')
def reward(points):
    m=Model()
    im=Image.new('RGBA',(384,240),(0,0,0,0))
    d=ImageDraw.Draw(im)
    accent='#ff3c31' if points<0 else ('#ffca39' if points>=10 else ('#6ae8d2' if points>=5 else '#ff7137'))
    d.polygon([(50,44),(358,44),(319,204),(12,204)],fill='#0b141df5')
    d.polygon([(40,44),(57,44),(20,204),(3,204)],fill=accent)
    d.polygon([(346,46),(373,46),(334,204),(307,204)],fill=accent)
    d.rectangle((65,111,141,133),fill=accent)
    if points>0:d.rectangle((92,84,114,160),fill=accent)
    label(d,(231,114),str(abs(points)),143 if abs(points)>=10 else 160,accent if abs(points)>=10 else '#fffff6')
    m.panel(m.mat('reward',pic=im),(0,0,0),.41,.256)
    m.write('penalty' if points<0 else ('reward' if points==1 else 'reward'+str(points)))

def timebomb():
    reward(-10)
    # A translucent pulse behind the silhouette keeps the scoring rings clear.
    m=Model()
    y,x=np.mgrid[-1:1:384j,-1:1:288j]
    falloff=np.exp(-5.8*(x**4+y**4))
    im=Image.new('RGBA',(288,384),'#ff1205')
    im.putalpha(Image.fromarray((falloff*247).astype('uint8')))
    m.panel(m.mat('redlight',pic=im),(0,0,-.06),1.26,1.82)
    for side in (-1,1):
        for v in (-1,1):
            m.box('ff3623',(.365*side,v*.33,0),(.028,.24,.022))
            m.box('ff3623',(.31*side,v*.45,0),(.138,.028,.022))
    m.prism('ff2816',(0,.69,0),[(0,.146),(-.144,-.092),(.144,-.092)],.025)
    m.box('fff4ce',(0,.705,.015),(.031,.088,.015))
    m.box('fff4ce',(0,.638,.015),(.031,.031,.015))
    m.write('alarm')
    m=Model()
    m.prism('ff5b1e',(0,0,0),[(-.114,-.085),(.034,-.103),(.088,.018),(.035,.065),(.046,.143),(-.096,.087)],.021,front='323a40')
    m.write('shard')
    m=Model()
    y,x=np.mgrid[-1:1:256j,-1:1:256j]
    t=np.arctan2(y,x)
    r=np.sqrt(x*x+y*y)*(1+.19*np.sin(8*t)+.08*np.sin(17*t))
    glow=np.exp(-7*r*r)
    arr=np.stack([255+0*r,34+221*np.minimum(1,glow*1.7),9+228*glow**3,255*np.minimum(1,glow*2)],axis=2)
    m.panel(m.mat('fireball',pic=Image.fromarray(arr.astype('uint8'))),(0,0,0),1.48,1.48)
    m.write('burst')

def effects():
    for n in (1,2,4,5,6,8,10,12,15):reward(n)
    m=Model()
    for i in range(4):
        angle=pi*(i*.5+.25)
        m.box('ffffff',(.10*cos(angle),.10*sin(angle),0),(.107,.022,.009),rot(2,angle))
    m.write('marker')
    for name,c in [('red','ff361b'),('blue','29ebff')]:
        m=Model();m.box(m.mat('line',c,alpha=.74),(0,0,-.5),(.002,.002,1));m.write(name)
        m=Model();m.cyl(c,(0,0,0),.022,.012);m.cyl('fffbee',(0,0,.008),.012,.01);m.write(name+'dot')
    m=Model();m.cyl('cd9447',(0,0,0),.005,.018,I,10);m.cyl('ffe195',(0,0,.008),.0055,.0014,I,10);m.write('case')
    for name,num,span in [('flare',17,.11),('sparks',24,.28)]:
        m=Model()
        for i in range(num):
            t=i*2*pi/num
            w=rng.uniform(.18,.82)*span
            a=np.array([sin(t),cos(t),rng.uniform(-.35,.35)])*w
            b=np.array([cos(t),-sin(t),0])*(.009 if name=='flare' else .009)
            p=a*.08 if name=='flare' else a*.77
            m.face(['ff6616','ffb530','fffae3'][i%3],[p-b,p+b,a])
        if name=='flare':
            y,x=np.mgrid[-1:1:128j,-1:1:128j]
            r=np.sqrt(x*x+y*y)
            im=Image.fromarray(np.stack([255+0*r,80+175*np.exp(-18*r*r),36+219*np.exp(-26*r*r),255*np.exp(-6*r*r)],axis=2).astype('uint8'))
            m.panel(m.mat('glow',pic=im),(0,0,.01),.235,.235)
        m.write(name)
    m=Model()
    y,x=np.mgrid[-1:1:128j,-1:1:128j]
    a=np.exp(-4*(x*x+y*y))*(.8+.2*np.cos(14*x+3*sin(1)+4*np.cos(y*5)))
    im=Image.new('RGBA',(128,128),'#c2d0d5');im.putalpha(Image.fromarray((a*116).astype('uint8')))
    m.mat('mist',pic=im)
    for i in range(3):m.panel('mist',(.024*i,.025*i,0),.14,.14,rot(1,pi*i/3))
    m.write('smoke')
if __name__=='__main__':
    hall(); plate(); pistol(); effects(); timebomb()

