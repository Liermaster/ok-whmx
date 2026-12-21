package cn.wuhua.daybook;

import android.graphics.Rect;
import java.util.*;

/** Shared facts from one image. No task owns or mutates the cached OCR list. */
final class FrameAnalysis {
  final List<Ocr.Word> text;
  final List<Ocr.Word> signs;
  final boolean calendar,puzzle,pass;
  FrameAnalysis(Vision v)throws Exception{
    List<Ocr.Word> raw=v.words(Vision.ALL);
    GameReader.Screen screen=new GameReader.Screen(raw);
    puzzle=puzzle(screen);pass=pass(screen);
    calendar=raw.stream().anyMatch(w->w.box.centerY()<75&&w.box.centerX()<v.leftX(245)&&w.text.contains("运营活动"));
    boolean timer=false,wallet=false;
    for(Ocr.Word w:raw){
      if(w.text.matches(".*(?:活动剩余|活动时间|倒计时|活动.余时间).*")&&w.text.matches(".*[0-9].*"))timer=true;
      if(w.box.centerX()>v.rightX(965)&&w.box.centerY()<90&&w.text.matches("[0-9,.，]+万?"))wallet=true;
    }
    List<Ocr.Word> plaques=Collections.emptyList();
    if(!puzzle&&!pass&&!calendar&&timer&&wallet&&PublicUpdates.name(screen.title())&&
       EventLayout.rightEntries(screen).isEmpty()){
      List<Rect> boxes=VerticalSigns.panels(v);
      if(boxes.size()>=3&&boxes.size()<=7){
        Map<String,Ocr.Word> unique=new LinkedHashMap<>();
        for(Rect b:boxes){
          String label=v.signName(b);
          if(!SeasonSight.navigationLabel(label)||!label.matches("[\\p{IsHan}]{4}"))continue;
          if(unique.put(label,new Ocr.Word(label,new Rect(b)))!=null){unique.clear();break;}
        }
        if(unique.size()>=3)plaques=new ArrayList<>(unique.values());
      }
    }
    signs=Collections.unmodifiableList(plaques);
    List<Ocr.Word> combined=new ArrayList<>(raw);
    combined.addAll(signs);
    text=Collections.unmodifiableList(combined);
  }
  GameReader.Screen event(){
    GameReader.Screen result=new GameReader.Screen(new ArrayList<>(text));
    result.vertical=signs;
    return result;
  }
  static boolean puzzle(GameReader.Screen s){
    int tools=0;boolean character=false,scene=false;
    for(Ocr.Word w:s.words){
      String t=w.text;
      if(t.matches("铲子|搬运|浇水"))tools++;
      if(t.contains("角色"))character=true;
      if(t.contains("情景")||t.contains("小花妖"))scene=true;
    }
    return tools>=2&&(scene||character);
  }
  static boolean pass(GameReader.Screen s){
    return s.has("短途游历")&&(s.has("秘宝")||s.has("购买")||s.has("任务"));
  }
  static boolean nonCombat(String name){
    return name.matches(".*(?:游历|通行证|商店|庐舍|园圃|纪事|剧情|故事|回顾|奖励|购买|签到|兑换|抽取|任务|活动说明).*");
  }
  // Only explicit battle labels or a corroborated theme/section pair are navigation targets.
  static boolean battleLink(String event,String label,Set<String> known){
    return !nonCombat(label)&&(EventLayout.entrance(label,known)
        ||"刹那春秋".equals(event)&&"垂落芳影".equals(label));
  }
}