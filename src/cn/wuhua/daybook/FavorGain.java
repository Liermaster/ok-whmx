package cn.wuhua.daybook;

import java.util.regex.*;

/** Add the displayed total once. These are per-level costs, not cumulative XP.
 * https://wiki.biligame.com/whmx/器者养成/感应 */
final class FavorGain {
  private static final int[] COST={0,3692,4923,6154,7385,9846,12308,14769,17231,19692};
  // A shimmer at the right edge can clip digits from the cost. The level
  // must agree with the visible prefix before using its full denominator.
  static FavorBook.Progress confirmed(FavorBook.Progress seen){
    if(seen==null||seen.level<1||seen.level>=COST.length||seen.current<0)return null;
    int cost=COST[seen.level];
    String prefix=String.valueOf(seen.limit);
    if(prefix.length()<3||!String.valueOf(cost).startsWith(prefix))return null;
    return new FavorBook.Progress(seen.level,seen.current,cost);
  }
  private static final Pattern SAVED=Pattern.compile("(?:lv\\.?)?(10|[1-9])级?(?:[·:：]?([0-9]{1,7})[/／]([0-9]{1,7}))?",Pattern.CASE_INSENSITIVE);
  private static final Pattern RAW=Pattern.compile("([0-9]{1,7})[/／]([0-9]{1,7})");

  static int amount(String text){
    String s=text.replace(" ","").replace('＋','+');
    return s.matches("\\+[1-9][0-9]{0,5}")?Integer.parseInt(s.substring(1)):0;
  }

  static FavorBook.Progress saved(String value){
    if(FavorBook.maxed(value))return FavorBook.MAX;
    String s=value.replaceAll("\\s+","");
    if(s.isEmpty())return new FavorBook.Progress(1,0,COST[1]);
    Matcher raw=RAW.matcher(s);
    if(raw.matches()){
      int limit=Integer.parseInt(raw.group(2));
      for(int i=1;i<COST.length;i++)
        if(COST[i]==limit)return new FavorBook.Progress(i,Integer.parseInt(raw.group(1)),limit);
      return null;
    }
    Matcher m=SAVED.matcher(s);
    if(!m.matches())return null;
    int level=Integer.parseInt(m.group(1));
    if(level==10)return FavorBook.MAX;
    int xp=m.group(2)==null?0:Integer.parseInt(m.group(2));
    // Older OCR sometimes clipped the last digit of the denominator.
    if(m.group(3)!=null&&!String.valueOf(COST[level]).startsWith(m.group(3)))return null;
    return new FavorBook.Progress(level,xp,COST[level]);
  }

  static FavorBook.Progress advance(FavorBook.Progress old,int points){
    if(old==null||points<=0||old.level<1||old.level>10||old.current<0)return null;
    if(old.level==10)return FavorBook.MAX;
    // Story/level locks can leave a real progress bar at e.g. 17725/3692.
    // Only a game reading can confirm a promotion or a max-level badge.
    long total=(long)old.current+points;
    if(old.limit<=0||total>9_999_999L)return null;
    return new FavorBook.Progress(old.level,(int)total,old.limit);
  }

  static void add(Runner r,String source,String name,int points)throws Exception{
    if(points<=0||name.isEmpty()||Store.accountKey(r.p).isEmpty())return;
    r.svc.check(r.token);
    String value=r.store.favor(r.p,name);
    if(FavorBook.maxed(value))return;
    FavorBook.Progress old=saved(value);
    FavorBook.Progress next=advance(old,points);
    if(next==null){
      r.log(source+" · "+name+" 好感 +"+points+"，原进度无法换算，保留原记录");
      return;
    }
    r.store.setFavor(r.p,name,next.display());
    r.gainedFavor.add(name);
    r.log(source+" · "+name+" 好感 +"+points+" · "+old.current+" → "+next.display());
  }
}
