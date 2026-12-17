#name, desk, window, ink, muted, keybase, baseedge, keytop, keyink, light
O=[('1  Grey, orange light','#b9bec4','#e4e7ea','#23282d','#66707a','#cdd2d7','#b3bac1','#f6f7f8','#23282d','#ff5a1f'),
('2  Charcoal, orange light','#8f959b','#202427','#f0f2f3','#9aa3aa','#111416','#000','#343a3f','#f0f2f3','#ff6a2b'),
('3  Sage, green light','#b4beb5','#dfe7df','#1f2b23','#5d6d62','#c3cfc4','#a9b7ab','#f7faf7','#1f2b23','#12a150'),
('4  Blush, blue light','#cdb9ba','#f3e2e2','#2e2226','#7d676c','#e0c8c9','#c9aeb0','#fffafa','#2e2226','#2b50ff'),
('5  Grey, yellow key','#b9bec4','#e8eaec','#1f2326','#656e76','#d9a400','#b88a00','#ffc91f','#1f2326','#1f2326'),
('6  White, blue key','#c3c9d2','#ffffff','#141a26','#647084','#1a37b8','#122784','#2f55f2','#ffffff','#ffffff')]
bars='<span class=bars>'+''.join(f'<i style="height:{h}px"></i>' for h in (10,20,32,24,36,18,28,12))+'</span>'
h='''<!doctype html><meta charset=utf-8><link rel=stylesheet href="https://fonts.googleapis.com/css2?family=Familjen+Grotesk:wght@400;500;600&display=swap"><style>*{box-sizing:border-box;margin:0}body{font-family:"Familjen Grotesk";width:1400px;display:grid;grid-template-columns:1fr 1fr}
.c{height:640px;background:var(--d);padding:26px 40px;display:flex;flex-direction:column;align-items:center;gap:20px}.n{align-self:flex-start;font-size:24px;font-weight:600;color:#14181b}
.w{width:620px;height:440px;border-radius:14px;background:var(--w);color:var(--i);position:relative;box-shadow:0 16px 40px #0003;text-align:center}nav{display:flex;gap:26px;justify-content:center;padding-top:24px;font-size:16px;color:var(--m)}nav b{color:var(--i);font-weight:600}
.k{width:184px;height:184px;margin:26px auto 24px;border-radius:32px;background:var(--b);box-shadow:0 16px 26px #0002,inset 0 -3px 0 var(--e);position:relative}.k div{position:absolute;inset:8px 14px 24px;border-radius:24px;background:var(--k);color:var(--t);display:flex;align-items:flex-end;padding:17px;font-size:24px;font-weight:500}.dot{width:12px;height:12px;border-radius:50%;background:var(--l)}.k .dot{position:absolute;inset:17px 17px auto auto}
h1{font-size:29px;font-weight:500}p{font-size:17px;color:var(--m);margin-top:8px}.pill{display:flex;align-items:center;gap:13px;height:54px;border-radius:15px;padding:0 24px;background:var(--k);color:var(--t);box-shadow:0 4px 0 var(--e),0 10px 20px #0002}.bars{display:flex;gap:5px;align-items:center}.bars i{width:5px;border-radius:3px;background:currentColor}</style>'''
for n,*v in O:
    st=';'.join(f'--{a}:{b}' for a,b in zip('dwimbektl',v))
    h+=f'<div class=c style="{st}"><div class=n>{n}</div><div class=w><nav><b>Home</b><span>Vocabulary</span><span>Settings</span></nav><div class=k><div>Right Alt<u class=dot></u></div></div><h1>Hold it. Talk. Let go.</h1><p>Your words appear where your cursor is.</p></div><div class=pill><span class=dot></span>{bars}</div></div>'
open('colors.html','w',encoding='utf-8').write(h)
