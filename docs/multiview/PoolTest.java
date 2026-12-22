import net.irisshaders.iris.backend.SharedResources;
import net.irisshaders.iris.gl.sampler.GlSampler;
import java.util.concurrent.atomic.AtomicInteger;
class PoolTest {
 public static void main(String[] args) throws Exception {
  for(int i=0;i<32;i++) {
   var d = new GlSampler.Description((i&1)!=0,(i&2)!=0,(i&4)!=0,(i&8)!=0,(i&16)!=0);
   assert SharedResources.index(d)==i;
  }
  var p=new SharedResources<Integer,Object>("test");
  var a=new String("device");var b=new String("device");
  var freed=new AtomicInteger();
  for(int cycle=0;cycle<500;cycle++) {
   try{p.retain(a,0,k->{throw new java.io.IOException();});throw new AssertionError();}
   catch(java.io.IOException expected){}
   var first=p.retain(a,0,k->new Object());
   for(int i=1;i<4;i++)assert first==p.retain(a,0,k->new Object());
   assert p.retain(b,0,k->new Object())!=first;
   assert p.retain(a,1,k->new Object())!=first;
   for(int i=0;i<3;i++)p.release(a,0,(k,v)->{throw new AssertionError();});
   p.release(b,0,(k,v)->freed.incrementAndGet());
   p.release(a,1,(k,v)->freed.incrementAndGet());
   p.release(a,0,(k,v)->{assert v==first;freed.incrementAndGet();});
  }
  assert freed.get()==1500;
  System.out.println("32 distinct keys and 500 four-view lifecycles OK");
 }
}
