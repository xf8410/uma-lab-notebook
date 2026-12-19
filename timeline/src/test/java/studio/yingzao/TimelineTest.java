package studio.yingzao;
import org.junit.Test;
import static org.junit.Assert.*;
public class TimelineTest {
 @Test public void allDurations(){
  for(int n=1;n<=12;n++) for(int s=1;s<=5;s++){
   Timeline t=new Timeline(n,s);
   assertEquals(n*s*24,t.frames);
   long prev=-1;
   for(int f=0;f<t.frames;f++){
    assertTrue(t.us(f)>prev); prev=t.us(f);
    assertEquals(f/(24*s),t.image(f));
    assertTrue(t.zoom(f)>=1f && t.zoom(f)<=1.121f);
   }
  }
 }
 @Test public void limits(){
  assertThrows(IllegalArgumentException.class,()->new Timeline(13,1));
  assertThrows(IllegalArgumentException.class,()->new Timeline(0,1));
  assertThrows(IllegalArgumentException.class,()->new Timeline(1,6));
  assertThrows(IllegalArgumentException.class,()->new Timeline(1,0));
  Timeline t=new Timeline(1,1);
  assertThrows(IndexOutOfBoundsException.class,()->t.image(t.frames));
  assertThrows(IndexOutOfBoundsException.class,()->t.us(-1));
 }
 @Test public void captions(){
  Timeline t=new Timeline(2,3);
  assertEquals(-1,t.caption(0,0)); assertEquals(0,t.caption(71,2));
  assertEquals(1,t.caption(72,2)); assertEquals(6,t.caption(143,7));
  assertThrows(IllegalArgumentException.class,()->t.caption(0,145));
 }
 @Test public void reverse(){
  Timeline t=new Timeline(2,1);
  assertEquals(1,t.zoom(0),.001); assertEquals(1.12,t.zoom(23),.001);
  assertEquals(t.zoom(23),t.zoom(24),.001); assertEquals(1,t.zoom(47),.001);
 }
}