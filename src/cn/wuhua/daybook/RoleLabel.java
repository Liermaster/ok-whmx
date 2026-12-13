package cn.wuhua.daybook;

import android.graphics.*;
import java.util.*;

/** Read the printed name, independent of the equipped skin, level or portrait. */
final class RoleLabel {
  static String key(String s){
    String name=Vision.norm(s).replace("汉漠拉比","汉谟拉比").replace("銅","铜");
    // Correct only complete, known OCR variants. Never match a partial name.
    switch(name){
      case "兔形陶顷":
      case "兔形陶损":
      case "兔形陶坝":return "兔形陶埙";
      case "少虞剑":return "少虡剑";
      case "可愛花束":return "可爱花束";
      case "利籃":return "利簋";
      case "微縮家具":return "微缩家具";
      case "秦公鎛":return "秦公镈";
      case "云雷纹大饶":return "云雷纹大铙";
      default:return name;
    }
  }

  static String line(Vision v,Rect area)throws Exception{
    Rect r=new Rect(area);
    if(!r.intersect(Vision.ALL))return "";
    Bitmap b=Bitmap.createBitmap(v.image,r.left,r.top,r.width(),r.height());
    try{return key(v.ocr.line(b,.32f,v.unitY()/v.unitX()));}
    finally{if(b!=v.image)b.recycle();v.recognized();}
  }

  static String at(Vision v,int cx,int cy,int width,int height)throws Exception{
    int w=Math.round(width*v.unitX()/2),h=Math.round(height*v.unitY()/2);
    return line(v,new Rect(cx-w,cy-h,cx+w,cy+h));
  }
}
