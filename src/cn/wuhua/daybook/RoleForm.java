package cn.wuhua.daybook;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Keeps the pictures and ordered tea options together until the user saves the form. */
final class RoleForm {
  static final int PORTRAIT=145, SPRITE=146;
  final Main a;
  final boolean skin, editing;
  final Bundle state;
  final LinearLayout box;
  final ArrayList<EditText> topics=new ArrayList<>(), questions=new ArrayList<>(), answers=new ArrayList<>();
  final ArrayList<String> roles=new ArrayList<>(), teas=new ArrayList<>();
  EditText name, outfit;
  Spinner profession, tea;
  String owner;
  Button ownerButton;
  Button portraitButton, spriteButton;
  ImageView portraitPreview, spritePreview;
  Uri portrait, sprite;
  RectF crop;
  AlertDialog dialog;
  boolean saving;

  RoleForm(Main a, Bundle state) {
    this.a=a; this.state=state;
    skin=state.getBoolean("skin"); editing=state.getBoolean("edit");
    box=a.column(); a.pad(box,18,8);
    portrait=state.getParcelable("portrait"); sprite=state.getParcelable("sprite"); crop=state.getParcelable("crop");
  }
  void show() {
    boolean answersOnly=editing&&!skin&&state.getBoolean("answersOnly");
    String who=state.getString("name","");
    TreeSet<String> leaves=new TreeSet<>();
    JSONObject person=null;
    for(int i=0;i<a.people.length();i++){
      JSONObject p=a.people.optJSONObject(i);
      roles.add(p.optString("name"));
      if(who.equals(p.optString("name"))) person=p;
      JSONArray ts=p.optJSONArray("teas");
      for(int j=0;ts!=null && j<ts.length();j++) leaves.add(ts.optString(j));
    }
    teas.add("自动匹配");teas.addAll(leaves);
    if(skin){
      box.addView(a.text("所属角色",15,true));
      owner=roles.contains(who)?who:roles.isEmpty()?"":roles.get(0);
      ownerButton=button(box,owner+"  ·  按职业选择",()->a.selectPerson("选择皮肤所属角色",roles,roles,i->{
        owner=roles.get(i);ownerButton.setText(owner+"  ·  按职业选择");
      }));
      outfit=field(box,"皮肤名称",state.getString("outfit",""));
    }else{
      name=field(box,"角色名称",who);name.setEnabled(!editing);
      box.addView(a.text("职业",15,true));
      List<String> classes=new ArrayList<>(Professions.JOBS);
      classes.add(0,Professions.UNKNOWN);
      profession=spinner(classes,state.getString("profession",person==null?"":person.optString("profession")));
      portraitButton=button(box,"选择立绘",()->pick(PORTRAIT));portraitPreview=preview();
    }
    spriteButton=button(box,"选择小人图",()->pick(SPRITE));spritePreview=preview();
    box.addView(a.secondary("可以选择静态截图，拖框保留休闲动作中的单个人物。",13));
    if(!skin){
      JSONObject note=null;
      try {note=Discovery.layer(a.store,"teaNotes").optJSONObject(who);}catch(JSONException e){a.toast("读取品茗资料失败");}
      box.addView(a.text("适配茶叶",15,true));
      tea=spinner(teas,state.getString("tea",note==null?"":note.optString("leaf")));
      if(answersOnly){
        for(int i=0;i<box.getChildCount();i++)box.getChildAt(i).setVisibility(View.GONE);
        String matches=person==null?"":GameData.join(person.optJSONArray("teas"),"、");
        box.addView(a.secondary(matches.isEmpty()?"适配茶叶将在喝茶时自动识别":"适配茶叶　"+matches,14));
      }
      JSONObject saved=note!=null ? note : editing ? person : null;
      box.addView(a.text("相知话题",15,true));
      LinearLayout ts=a.column();box.addView(ts);
      List<String> initial=state.getStringArrayList("topics");
      if(initial==null){initial=new ArrayList<>(); JSONArray arr=saved==null?null:saved.optJSONArray("topics");
        for(int i=0;arr!=null&&i<arr.length();i++)initial.add(arr.optString(i));}
      for(String t:initial) addTopic(ts,t);
      if(topics.isEmpty())addTopic(ts,"");
      button(box,"添加话题",()->addTopic(ts,""));
      box.addView(a.text("契合对话",15,true));
      LinearLayout qs=a.column();box.addView(qs);
      List<String> q=state.getStringArrayList("questions"),ans=state.getStringArrayList("answers");
      if(q==null){q=new ArrayList<>();ans=new ArrayList<>();JSONArray arr=saved==null?null:saved.optJSONArray("branches");
        for(int i=0;arr!=null&&i<arr.length();i++){JSONArray pair=arr.optJSONArray(i);if(pair==null)continue;q.add(pair.optString(0));ans.add(pair.optString(1));}}
      for(int i=0;i<q.size();i++) addPair(qs,q.get(i),ans.get(i));
      if(questions.isEmpty())addPair(qs,"","");
      button(box,"添加下一组对话",()->addPair(qs,"",""));
      if(note!=null&&!answersOnly){localPreview(portraitPreview,note.optJSONObject("portrait"));localPreview(spritePreview,note.optJSONObject("sprite"));}
    }
    if(portrait!=null) loadPreview(portraitPreview,portrait,null);
    if(sprite!=null) loadPreview(spritePreview,sprite,crop);
    dialog=new AlertDialog.Builder(a).setTitle(answersOnly?who+" · 品茗选项":skin?"导入新皮肤":editing?"编辑角色资料":"导入新角色")
        .setView(a.scrolling(box)).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
    dialog.setOnDismissListener(d->{if(a.roleForm==this)a.roleForm=null;});
    dialog.show(); dialog.getButton(-1).setOnClickListener(v->save());
  }
  EditText field(LinearLayout parent,String hint,String value){
    EditText e=new EditText(a);e.setSingleLine();e.setHint(hint);e.setContentDescription(hint);
    e.setText(value);parent.addView(e);return e;
  }
  Button button(LinearLayout parent,String label,Runnable action){
    Button b=new Button(a);b.setText(label);b.setOnClickListener(v->action.run());parent.addView(b);return b;
  }
  Spinner spinner(List<String> names,String current){
    Spinner s=new Spinner(a);s.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,names));
    s.setSelection(Math.max(0,names.indexOf(current)));box.addView(s);return s;
  }
  void addTopic(LinearLayout group,String value){topics.add(field(group,"话题 "+(topics.size()+1),value));}
  void addPair(LinearLayout group,String q,String ans){
    int index=questions.size()+1;
    questions.add(field(group,"第 "+index+" 组 · 题目",q));answers.add(field(group,"第 "+index+" 组 · 正确回答",ans));
  }
  ImageView preview(){
    ImageView view=new ImageView(a);box.addView(view,new LinearLayout.LayoutParams(-1,a.dp(112)));
    view.setVisibility(View.GONE);return view;
  }
  void localPreview(ImageView v,JSONObject row){
    if(row==null)return;
    String file=RoomPictures.file(a,row.optString("local")).getPath();
    BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=2;
    Bitmap b=BitmapFactory.decodeFile(file,options);if(b!=null){v.setImageBitmap(b);v.setVisibility(View.VISIBLE);}
  }
  void loadPreview(ImageView v,Uri uri,RectF area){
    new Thread(()->{try{
      Bitmap bitmap=RoomPictures.decode(a,uri,area,640);
      a.runOnUiThread(()->{if(a.roleForm==this && uri.equals(v==portraitPreview?portrait:sprite)
          && (v!=spritePreview || Objects.equals(area,crop))){v.setImageBitmap(bitmap);v.setVisibility(View.VISIBLE);}else bitmap.recycle();});
    }catch(Exception e){a.runOnUiThread(()->a.toast("图片读取失败"));}},"RolePreview").start();
  }
  void pick(int kind){
    a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),kind);
  }
  void received(int kind,Uri uri){
    if(kind==PORTRAIT){portrait=uri;loadPreview(portraitPreview,uri,null);return;}
    new Thread(()->{try{
      Bitmap thumb=RoomPictures.decode(a,uri,null,1024);
      a.runOnUiThread(()->{if(a.roleForm!=this){thumb.recycle();return;}
        CropView view=new CropView(a,thumb);
        AlertDialog pick=new AlertDialog.Builder(a).setTitle("拖框选择小人，或保留整图").setView(view)
            .setNegativeButton("取消",null).setPositiveButton("使用选区",(d,i)->{sprite=uri;crop=new RectF(view.selected);loadPreview(spritePreview,uri,crop);}).create();
        pick.setOnDismissListener(d->thumb.recycle());pick.show();
      });
    }catch(Exception e){a.runOnUiThread(()->a.toast("图片读取失败"));}},"SpriteCrop").start();
  }
  static ArrayList<String> strings(List<EditText> fields){
    ArrayList<String> result=new ArrayList<>();for(EditText f:fields)result.add(f.getText().toString().trim());return result;
  }
  Bundle snapshot(){
    Bundle out=new Bundle(state);
    if(skin){out.putString("name",owner);out.putString("outfit",outfit.getText().toString());}
    else{out.putString("name",name.getText().toString());out.putString("tea",String.valueOf(tea.getSelectedItem()));
      out.putString("profession",String.valueOf(profession.getSelectedItem()));
      out.putStringArrayList("topics",strings(topics));out.putStringArrayList("questions",strings(questions));out.putStringArrayList("answers",strings(answers));}
    out.putParcelable("portrait",portrait);out.putParcelable("sprite",sprite);out.putParcelable("crop",crop);return out;
  }
  void save(){
    if(saving)return;
    String who=skin?owner:name.getText().toString().trim();
    String costume=skin?outfit.getText().toString().trim():"基础外观";
    try{
      if(skin&&(sprite==null||costume.isEmpty()))throw new Exception("请填写皮肤名并选择小人图");
      List<String> pairs=new ArrayList<>();
      for(int i=0;i<questions.size();i++){
        String q=questions.get(i).getText().toString().trim(),ans=answers.get(i).getText().toString().trim();
        if(!q.isEmpty()||!ans.isEmpty())pairs.add(q+" → "+ans);
      }
      JSONObject note=skin?null:TeaNote.create(who,String.join("\n",strings(topics)),String.join("\n",pairs),
          tea.getSelectedItemPosition()==0?"":String.valueOf(tea.getSelectedItem()));
      if(note!=null&&state.getBoolean("answersOnly")){
        JSONObject old=Discovery.layer(a.store,"teaNotes").optJSONObject(who);
        if(old!=null&&old.has("profession"))note.put("profession",old.optString("profession"));
      }else if(note!=null)note.put("profession",String.valueOf(profession.getSelectedItem()));
      saving=true;dialog.setCancelable(false);dialog.getButton(-1).setEnabled(false);dialog.getButton(-2).setEnabled(false);
      Uri selectedPortrait=portrait, selectedSprite=sprite;
      RectF selectedCrop=crop==null?null:new RectF(crop);
      new Thread(()->{try{
        if(skin)RoomPictures.addSkin(a.store,who,costume,selectedSprite,selectedCrop);
        else RoomPictures.saveRole(a.store,note,!editing,selectedPortrait,selectedSprite,selectedCrop);
        a.runOnUiThread(()->{if(!a.isDestroyed()){dialog.dismiss();a.loadGameData();a.redraw();a.toast("已保存 "+who+(skin?" · "+costume:""));}});
      }catch(Exception e){a.runOnUiThread(()->{if(!a.isDestroyed()){saving=false;dialog.setCancelable(true);
        dialog.getButton(-1).setEnabled(true);dialog.getButton(-2).setEnabled(true);a.toast(e.getMessage());}});}},"SaveRole").start();
    }catch(Exception e){a.toast(e.getMessage());}
  }

  static final class CropView extends View {
    final Bitmap bitmap; final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
    final RectF bounds=new RectF(),selected=new RectF(0,0,1,1);float startX,startY;
    CropView(Main a,Bitmap bitmap){super(a);this.bitmap=bitmap;setContentDescription("拖动框选人物");}
    @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),resolveSize(getResources().getDisplayMetrics().heightPixels/2,h));}
    @Override protected void onDraw(Canvas canvas){
      float scale=Math.min(getWidth()/(float)bitmap.getWidth(),getHeight()/(float)bitmap.getHeight());
      float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;
      bounds.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
      paint.setStyle(Paint.Style.FILL);canvas.drawBitmap(bitmap,null,bounds,paint);
      paint.setColor(0xff00ad8b);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3);
      canvas.drawRect(bounds.left+selected.left*w,bounds.top+selected.top*h,bounds.left+selected.right*w,bounds.top+selected.bottom*h,paint);
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
      if(bounds.isEmpty())return false;
      float x=Math.max(0,Math.min(1,(e.getX()-bounds.left)/bounds.width()));
      float y=Math.max(0,Math.min(1,(e.getY()-bounds.top)/bounds.height()));
      if(e.getAction()==MotionEvent.ACTION_DOWN){startX=x;startY=y;return true;}
      if(e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_UP){
        if(Math.abs(x-startX)*bitmap.getWidth()>=4 && Math.abs(y-startY)*bitmap.getHeight()>=4)
          selected.set(Math.min(x,startX),Math.min(y,startY),Math.max(x,startX),Math.max(y,startY));
        invalidate();
      }
      return true;
    }
  }
}
