package cn.wuhua.daybook;

import android.content.Context;
import android.graphics.Point;
import java.io.InputStream;
import java.util.ArrayList;
import org.json.JSONArray;

/** The workroom shelf and door can obscure most of the cat. The red
 * ear only proposes a candidate. Check the shaded face, eyes and jaw together. */
final class WorkshopShelf {
  private static final class Head {
    final int dx,dy,minX,maxX,minY,maxY;
    final int[] offsets,rgb;
    Head(JSONArray data,float scale)throws Exception{
      dx=Math.round(data.getInt(0)*scale);
      dy=Math.round(data.getInt(1)*scale);
      JSONArray probes=data.getJSONArray(2);
      offsets=new int[probes.length()];rgb=new int[offsets.length];
      int l=0,t=0,b=0,r=0;
      for(int i=0;i<offsets.length;i++){
        JSONArray p=probes.getJSONArray(i);
        int x=Math.round(p.getInt(0)*scale),y=Math.round(p.getInt(1)*scale);
        l=Math.min(l,x);t=Math.min(t,y);r=Math.max(r,x);b=Math.max(b,y);
        offsets[i]=x+1280*y;
        rgb[i]=(p.getInt(2)<<16)|(p.getInt(3)<<8)|p.getInt(4);
      }
      minX=-l;maxX=1280-r;minY=-t;maxY=720-b;
    }

    boolean matches(int[] frame,int center) {
      int error=0,large=0;
      for(int i=0;i<offsets.length;i++){
        int a=frame[center+offsets[i]],b=rgb[i];
        int delta=Math.abs((a>>16&255)-(b>>16&255))+Math.abs((a>>8&255)-(b>>8&255))+Math.abs((a&255)-(b&255));
        if(delta>92&&++large>8)return false;
        error+=delta;
        if((i==7&&error>385)||(i==35&&error>1180))return false;
      }
      return error<offsets.length*26;
    }
  }
  private final ArrayList<Head> heads=new ArrayList<>(),door=new ArrayList<>();

  WorkshopShelf(Context context)throws Exception{
    try(InputStream in=context.getAssets().open("cat-sites/workshop-shelf.json")){
      JSONArray a=new JSONArray(Store.read(in));
      for(float scale:new float[]{1f,.92f,1.09f,.82f,1.2f,.72f,1.32f,.62f})
        for(int j=0;j<a.length();j++)(j==2?door:heads).add(new Head(a.getJSONArray(j),scale));
    }
  }

  Point locate(int[] frame,Point ignore,boolean atDoor){
    ArrayList<Head> scans=atDoor?door:heads;
    int bottom=atDoor?700:397;
    for(int y=atDoor?165:45;y<bottom;y++)for(int x=0;x<1280;x++){
      int z=frame[y*1280+x],r=z>>16&255,g=z>>8&255,b=z&255;
      if(r<129||r-g<81||r-b<71||Math.abs(b-g)>30)continue;
      for(int i=0;i<scans.size();i++){
        Head h=scans.get(i);
        int cx=x+h.dx,cy=y+h.dy;
        if(cx<h.minX||cx>=h.maxX||cy<h.minY||cy>=h.maxY||ignore!=null&&Math.abs(cx-ignore.x)<20&&Math.abs(cy-ignore.y)<17)continue;
        if(h.matches(frame,cy*1280+cx))return new Point(cx,cy);
      }
    }
    return null;
  }
}
