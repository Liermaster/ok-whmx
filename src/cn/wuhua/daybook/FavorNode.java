package cn.wuhua.daybook;

import android.graphics.*;

/** Locate the small white diamond inside the red badge above the XP strip. */
final class FavorNode {
  private static boolean bright(int c){
    return Color.red(c)>203&&Color.green(c)>176&&Color.blue(c)>144;
  }

  // OCR still sees the next XP value through the darkened unlock overlay.
  // Both edges of the share button have to be back to their normal colour.
  static boolean undimmed(Vision v){
    for(int x:new int[]{1021,1188}){
      Point p=v.anchored(x,641,1280,720);
      int c=v.pixels[p.y*1280+p.x];
      if(Color.red(c)<96||Color.red(c)-Color.green(c)<54)return false;
    }
    return true;
  }

  static Point target(Vision v,FavorBook.Progress xp)throws Exception{
    if(xp==null||xp.level>=10||!xp.capped()||!undimmed(v))return null;
    for(Rect roi:new Rect[]{new Rect(40,501,986,691),Runner.ALL,v.anchored(new Rect(680,580,993,685),640,720)}){
      for(Ocr.Word w:v.words(roi)){
        FavorBook.Progress actual=FavorGain.confirmed(FavorBook.parse(w.text));
        if(actual==null||!actual.display().equals(xp.display()))continue;
        Point mark=badge(v,w.box.centerX(),w.box.centerY());
        if(mark!=null)return mark;
      }
    }
    return null;
  }

  static Point badge(Vision v,int cx,int cy){
    float sx=v.unitX(),sy=v.unitY();
    if(cx<80||cx>980||cy<482||cy>700)return null;
    Point found=null;
    int best=0;
    // The node and its progress strip move together. Keep the search away
    // from the inventory, irrelevant gift notifications and the share button.
    for(int y=cy-Math.round(141*sy);y<=cy-Math.round(89*sy);y++){
      for(int x=cx-Math.round(20*sx);x<=Math.min(965,cx+Math.round(66*sx));x++){
        if(!bright(v.pixels[y*1280+x]))continue;
        int white=0,red=0;
        for(int dy=-7;dy<=7;dy++){
          for(int dx=-7;dx<=7;dx++){
            int dist=Math.abs(dx)+Math.abs(dy);
            if(dist>9||dist==4)continue;
            int c=v.pixels[(y+Math.round(dy*sy))*1280+x+Math.round(dx*sx)];
            if(dist<4){if(bright(c))white++;}
            else if(Color.red(c)>161&&Color.red(c)-Color.green(c)>68&&Color.red(c)-Color.blue(c)>52)red++;
          }
        }
        if(white<17||red<68)continue;
        if(found!=null&&(Math.abs(found.x-x)>7||Math.abs(found.y-y)>7))return null;
        if(white*3+red>best){found=new Point(x,y);best=white*3+red;}
      }
    }
    if(found==null)return null;
    found.offset(-Math.round(26*sx),Math.round(26*sy));
    return found;
  }

  // The title arches around the portrait, so it is not a horizontal OCR
  // line. Check all five parts and the two empty sides of the teal banner.
  private static final String[] STEP={"","感应","倾盖","投契","相惜","鹿鸣","纹枰论道","推心置腹","风雨同舟","莫逆之交","高山流水"};
  static String reward(int level){
    if(level==10)return "特别印记";
    if(level==5||level==9)return "观察报告与语音";
    if(level==3||level==7)return "语音";
    return "常击提升";
  }
  static String step(int n){return STEP[n];}
  static boolean notice(String title,String body,int level){
    if(level<2||level>10||body.matches(".*(消耗|购买|兑换|赠送|是否|确认同享|未解锁).*"))return false;
    boolean named=body.contains(STEP[level])||title.contains(STEP[level]);
    boolean heading=title.contains("新内容解锁")||title.contains("解锁新内容");
    boolean item=level==10?body.contains("特别印记")||body.contains("高山流水语录"):
      level%2==0?body.contains(STEP[level-1])&&body.contains(STEP[level]):
      body.contains("语音")||body.contains("之谈")||
      (level==5||level==9)&&body.contains("观察报告")||
      level==7&&body.matches(".*(战斗登场|破局成功|破局失败).*");
    return heading&&(named||item)||named&&item&&body.contains("解锁");
  }
  static boolean after(Vision v,int next)throws Exception{
    if(undimmed(v))return false;
    if(unlocked(v))return true;
    StringBuilder title=new StringBuilder(),body=new StringBuilder();
    for(Ocr.Word w:v.words(Vision.ALL)){
      int x=w.box.centerX(),y=w.box.centerY();
      if(x<184||x>1032||y<63||y>569)continue;
      String word=Vision.norm(w.text);body.append(word);
      if(x>=343&&x<=940&&y<326)title.append(word);
    }
    return notice(title.toString(),body.toString(),next);
  }
  static boolean unlocked(Vision v){
    if(undimmed(v))return false;
    // Voice lines and reports can change the panel's height. The arc and
    // banner move together, while their content varies by character.
    for(int dy:new int[]{0,-18,18,-36,36,-54,54,-72})if(banner(v,dy))return true;
    return false;
  }
  private static boolean banner(Vision v,int offset){
    for(int i=-2;i<=2;i++){
      int count=0,center=164+i*i*14+offset;
      for(int dy=-28;dy<=28;dy+=3)for(int dx=-28;dx<=28;dx+=3){
        Point p=v.anchored(640+i*69+dx,center+dy,640,360);
        int c=v.pixels[p.y*1280+p.x];
        if(bright(c)&&Color.green(c)>205)count++;
      }
      if(count<48)return false;
    }
    for(int x:new int[]{500,785}){
      int teal=0;
      for(int y=269;y<=353;y+=6){
        Point p=v.anchored(x,y+offset,640,360);
        int c=v.pixels[p.y*1280+p.x];
        if(Color.green(c)>42&&Color.green(c)-Color.red(c)>17&&Math.abs(Color.green(c)-Color.blue(c))<25)teal++;
      }
      if(teal<10)return false;
    }
    return true;
  }
}
