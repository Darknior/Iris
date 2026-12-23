"""Render the published charts from the aggregate CSVs."""
import csv
from pathlib import Path
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.ticker import MultipleLocator

navy='#0e1c2c'
ink='#f2f7fc'
muted='#a9bed1'
green='#6de7c2'
blue='#7cbcff'
gold='#ffcf78'
plt.rcParams.update({'font.family':'DejaVu Sans','font.size':11,'text.color':ink,
    'axes.facecolor':navy,'figure.facecolor':navy,'axes.edgecolor':navy,
    'xtick.color':muted,'ytick.color':ink,'axes.spines.top':False,
    'axes.spines.right':False,'axes.spines.left':False,'axes.spines.bottom':False})

def plot(file,title,subtitle,labels,cols,foot):
    n=len(labels)
    fig,axes=plt.subplots(1,len(cols),figsize=(13,2.7+.46*n),dpi=150)
    height=fig.get_figheight()
    fig.subplots_adjust(left=.295,right=.965,top=1-1.6/height,bottom=.78/height,wspace=.17)
    def text(x,down,s,c=ink,sz=11):fig.text(x,1-down/height,s,va='top',color=c,fontsize=sz,weight='bold' if sz>14 else 'normal')
    text(.032,.15,'COUCHCRAFT OMEGA IRIS     /     MINECRAFT JAVA 26.3                                     4 VIEWS     •     1080p     •     RX 9070 XT',green,10)
    text(.032,.42,title,sz=19)
    text(.032,.88,subtitle,muted)
    text(.032,height-.34,foot,muted,10)
    for i,(ax,(name,color,vals)) in enumerate(zip(axes,cols)):
        high=max(vals)
        ax.set_xlim(0,high*1.29)
        ax.set_ylim(n-.5,-.5)
        ax.set_title(name,loc='left',color=color,size=12,weight='bold',pad=10)
        ax.set_yticks(range(n),labels if not i else ['']*n)
        ax.tick_params(length=0,pad=10)
        ax.set_axisbelow(True)
        ax.xaxis.set_major_locator(MultipleLocator(20 if high>40 else 10))
        ax.grid(axis='x',color='#26394b',linewidth=.8)
        ax.barh(range(n),vals,color=color,height=.36)
        for k,v in enumerate(vals):
            ax.text(v+high*.029,k,f'{v:.1f}',va='center',fontsize=11,weight='bold')
    fig.savefig(file,dpi=150)
    plt.close(fig)

def read(name):
    with open(name) as f:return list(csv.DictReader(f))

if Path('frames.csv').exists():
    data=read('frames.csv')
    rows=[r for r in data if r['phase']=='P4' and r['stage'] not in ('vk','r10','r08')]
    def col(k):return [float(r['fps']) for r in data if r['phase']==k and r['stage'] not in ('vk','r10','r08')]
    plot('progression.png','What changes when the fourth player joins?',
        'OpenGL   /   32 chunks   /   Complementary Unbound HIGH   /   VSync off   /   120 FPS cap',
        [f"{i+1:02d}   {r['label']}" for i,r in enumerate(rows)],
        [('P4 join   ·   mean FPS',green,col('P4')),('Four players walking   ·   mean FPS',blue,col('walk'))],
        'One run per step. The join includes profile selection. Walking starts nine seconds after route setup and lasts one minute.')
if Path('backends.csv').exists():
    rows=read('backends.csv')
    by={r['run']:r for r in rows}
    keys='glA glB glC glD glR vkA vkB vkC vkD'.split()
    variants=dict(A='Baseline',B='Shared textures',C='Shared + bindings',D='Baseline repeat',R='Bindings repeat')
    def column(k):return [float(by[i][k]) for i in keys]
    plot('iris.png','Sharing shader resources across four cameras',
        'SDL x11   /   22-second walks   /   32 chunks   /   Complementary Unbound HIGH   /   Compare within each backend',
        [by[i]['backend']+'   ·   '+variants[i[-1]] for i in keys],
        [('Mean FPS   ·   higher is better',green,column('fps')),('P99 frame time   ·   ms, lower is better',gold,column('p99_ms'))],
        'A and D use independent resources. Compare each backend separately. Run-to-run variation is visible in the repeated baseline.')
