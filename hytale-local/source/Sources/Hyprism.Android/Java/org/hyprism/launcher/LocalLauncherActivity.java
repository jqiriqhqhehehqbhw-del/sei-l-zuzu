// Copyright (C) 2026 Hyprism Launcher contributors
// SPDX-License-Identifier: GPL-3.0-only
package org.hyprism.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.content.ContentUris;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;

public final class LocalLauncherActivity extends Activity {
    private static final int PICK_EXE=31,PICK_SHORTCUT=32,STORAGE_REQUEST=33,PICK_FOLDER=34;
    private int pendingPick;
    private boolean importing;
    private static final int MAX_DEPTH=64;
    private static final String[][] WINLATORS={
        {"com.winlator","com.winlator.XServerDisplayActivity"},
        {"com.winlator.cmod","com.winlator.cmod.XServerDisplayActivity"},
        {"com.cmodded.winlator","com.winlator.XServerDisplayActivity"},
        {"com.winlator.star","com.winlator.star.XServerDisplayActivity"},
        {"com.winlator.banner","com.winlator.star.XServerDisplayActivity"},
        {"com.winhub.hernandez","com.winhub.hernandez.XServerDisplayActivity"}
    };
    private TextView status;
    private String exe,shortcut;
    private SharedPreferences prefs;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("local_windows_launcher",MODE_PRIVATE);
        exe=prefs.getString("exe",""); shortcut=prefs.getString("shortcut","");
        if(state!=null) pendingPick=state.getInt("pendingPick");
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(0xff101923);
        LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24),dp(16),dp(24),dp(16)); scroll.addView(body);
        body.addView(text("HYTALE MOBILE  /  LOCAL",12,0xff96b7d0));
        body.addView(text("Escolha como jogar",27,0xfff1f5f9));
        body.addView(text("Abra o launcher oficial ou use uma instalação local. A autenticação do jogo continua intacta.",14,0xffaebdcb));
        button(body,"Conta oficial  ›",()->startActivity(new Intent().setComponent(new ComponentName(getPackageName(),"org.hyprism.launcher.MainActivity"))));
        button(body,"macOS ARM64  •  abrir instalação local",this::launchMac);
        body.addView(text("WINDOWS  /  RUNTIME EXTERNO",12,0xff96b7d0));
        button(body,"Selecionar executável (.exe)",()->pick(PICK_EXE));
        button(body,"Importar pasta completa do jogo",()->pick(PICK_FOLDER));
        button(body,"Executar .exe via MiceWine (experimental)",this::launchExe);
        button(body,"Selecionar atalho Winlator (.desktop)",()->pick(PICK_SHORTCUT));
        button(body,"Executar atalho Winlator",this::launchShortcut);
        button(body,"Abrir runtime para configurar o jogo",this::openRuntime);
        button(body,"Limpar seleção",()->{exe="";shortcut="";prefs.edit().clear().apply();refresh();});
        status=text("",14,0xffd6e0ea);status.setTextIsSelectable(true);body.addView(status);
        body.addView(text("Mantenha o executável, DLLs e dados na pasta original. Para Winlator, crie um atalho do jogo no contêiner e use Export for Frontend. Não inclui Wine, Box64 ou arquivos do jogo.",13,0xffaebdcb));
        setContentView(scroll);refresh();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(5),0,dp(5));return t;
    }
    private void button(LinearLayout body,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(0xffeef5fc);
        b.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.START);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xff202e3c);bg.setCornerRadius(dp(10));bg.setStroke(dp(1),0xff354b5d);
        b.setBackground(bg);b.setPadding(dp(15),dp(8),dp(15),dp(8));b.setMinHeight(dp(48));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));body.addView(b,lp);
        b.setOnClickListener(v->{try{action.run();}catch(Exception e){error(e.getMessage());}});
    }
    private void refresh(){status.setText("EXE: "+(exe.isEmpty()?"não selecionado":exe)+"\nAtalho: "+(shortcut.isEmpty()?"não selecionado":shortcut));}
    private void error(String message){
        android.util.Log.w("HyprismLocal",message==null?"Falha desconhecida":message);
        new AlertDialog.Builder(this).setTitle("Não foi possível iniciar").setMessage(message==null?"Falha desconhecida.":message).setPositiveButton("OK",null).show();
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putInt("pendingPick",pendingPick);super.onSaveInstanceState(state);}
    private void pick(int request){
        if(checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            pendingPick=request;requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,android.Manifest.permission.WRITE_EXTERNAL_STORAGE},STORAGE_REQUEST);return;
        }showPicker(request);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request!=STORAGE_REQUEST)return;
        int p=pendingPick;pendingPick=0;
        if(results.length>1&&results[0]==PackageManager.PERMISSION_GRANTED&&results[1]==PackageManager.PERMISSION_GRANTED){if(p==PICK_EXE||p==PICK_SHORTCUT||p==PICK_FOLDER)showPicker(p);}
        else error("Permita a leitura do armazenamento.");
    }
    private void showPicker(int request){
        if(importing){error("Uma importação já está em andamento.");return;}
        Intent i=new Intent(request==PICK_FOLDER?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        if(request!=PICK_FOLDER){i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);}
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if(android.os.Build.VERSION.SDK_INT>=26)
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
        startActivityForResult(i,request);
    }
    private String readableSharedPath(String root,String path){
        if(path==null||path.isEmpty())return null;
        try{String safe=WindowsFiles.inside(root,new File(path));File f=new File(safe);return f.isFile()&&f.canRead()?safe:null;}
        catch(IOException|SecurityException e){return null;}
    }
    private String queryColumn(Uri uri,String column){
        try(Cursor c=getContentResolver().query(uri,new String[]{column},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getString(0);
        }catch(Exception ignored){}
        return null;
    }
    private String pathFromUri(Uri uri){
        String root=Environment.getExternalStorageDirectory().getAbsolutePath();
        if("file".equals(uri.getScheme()))return readableSharedPath(root,uri.getPath());
        String authority=uri.getAuthority();
        if(DocumentsContract.isDocumentUri(this,uri)){
            try{
                String id=DocumentsContract.getDocumentId(uri);
                if("com.android.externalstorage.documents".equals(authority)&&id.startsWith("primary:")){
                    String path=readableSharedPath(root,WindowsFiles.sharedPath(root,id));if(path!=null)return path;
                }
                if("com.android.providers.downloads.documents".equals(authority)){
                    if(id.startsWith("raw:")){String path=readableSharedPath(root,id.substring(4));if(path!=null)return path;}
                    if(id.matches("[0-9]+")){
                        long n=Long.parseLong(id);
                        for(String base:new String[]{"content://downloads/public_downloads","content://downloads/all_downloads"}){
                            String path=readableSharedPath(root,queryColumn(ContentUris.withAppendedId(Uri.parse(base),n),"_data"));if(path!=null)return path;
                        }
                    }
                    if(id.matches("ms[ff]:[0-9]+")){
                        long n=Long.parseLong(id.substring(id.indexOf(':')+1));
                        String path=readableSharedPath(root,queryColumn(ContentUris.withAppendedId(Uri.parse("content://media/external/downloads"),n),"_data"));if(path!=null)return path;
                    }
                }
            }catch(Exception ignored){}
        }
        if("com.android.providers.downloads.documents".equals(authority)||"com.android.externalstorage.documents".equals(authority)||"media".equals(authority)||"downloads".equals(authority))
            return readableSharedPath(root,queryColumn(uri,"_data"));
        return null;
    }
    private String safeName(String name)throws IOException{
        if(name==null||name.isEmpty()||name.equals(".")||name.equals("..")||name.indexOf('/')>=0||name.indexOf('\\')>=0||name.indexOf('\0')>=0||name.indexOf('\n')>=0||name.indexOf('\r')>=0)
            throw new IOException("Nome de arquivo inválido.");
        return name;
    }
    private File newImportDirectory()throws IOException{
        File base=new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"HytaleMobile");
        if(!base.isDirectory()&&!base.mkdirs())throw new IOException("Não foi possível criar Downloads/HytaleMobile.");
        File dir=new File(base,"import-"+java.util.UUID.randomUUID().toString());
        if(!dir.mkdir())throw new IOException("Não foi possível criar a pasta de importação.");
        return dir;
    }
    private void copyDocument(Uri uri,File dest)throws IOException{
        try(InputStream in=getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException("Não foi possível ler "+dest.getName());
            if(!dest.createNewFile())throw new IOException("Arquivo duplicado: "+dest.getName());
            try(OutputStream out=new FileOutputStream(dest)){
                byte[] buf=new byte[128*1024];int n;while((n=in.read(buf))!=-1){out.write(buf,0,n);}
            }
        }
    }
    private void copyTree(Uri tree,String id,File dir,int depth,ArrayList<File> executables)throws IOException{
        if(depth>MAX_DEPTH)throw new IOException("Estrutura de pastas muito profunda.");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor c=getContentResolver().query(children,cols,null,null,null)){
            if(c==null)throw new IOException("Não foi possível listar a pasta.");
            while(c.moveToNext()){
                String childId=c.getString(0),name=safeName(c.getString(1)),mime=c.getString(2);
                File target=new File(dir,name);
                WindowsFiles.inside(dir.getAbsolutePath(),target);
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){
                    if(!target.mkdir())throw new IOException("Pasta duplicada: "+name);
                    copyTree(tree,childId,target,depth+1,executables);
                }else{
                    copyDocument(DocumentsContract.buildDocumentUriUsingTree(tree,childId),target);
                    if(WindowsFiles.extension(name,".exe"))executables.add(target);
                }
            }
        }
    }
    private void removePartial(File f){
        if(f==null)return;
        if(f.isDirectory()){File[] files=f.listFiles();if(files!=null)for(File child:files)removePartial(child);}
        f.delete();
    }
    private void selectPath(String path,int request)throws IOException{
        String expected=request==PICK_EXE?".exe":".desktop";
        if(!WindowsFiles.extension(path,expected))throw new IOException("Selecione um arquivo "+expected+".");
        if(request==PICK_EXE){String arch=WindowsFiles.architecture(new File(path));exe=path;prefs.edit().putString("exe",path).apply();refresh();status.append("\nArquitetura: "+arch);}
        else{shortcut=path;prefs.edit().putString("shortcut",path).apply();refresh();}
    }
    private void selectImportedExe(ArrayList<File> files){
        ArrayList<String> labels=new ArrayList<>();
        for(File f:files)labels.add(f.getAbsolutePath());
        if(files.isEmpty()){error("Pasta importada, mas nenhum .exe foi encontrado.");return;}
        if(files.size()==1){try{selectPath(labels.get(0),PICK_EXE);}catch(IOException e){error(e.getMessage());}return;}
        new AlertDialog.Builder(this).setTitle("Selecione o executável do jogo").setItems(labels.toArray(new String[0]),(d,n)->{
            try{selectPath(labels.get(n),PICK_EXE);}catch(IOException e){error(e.getMessage());}
        }).setNegativeButton("Cancelar",null).show();
    }
    private void importDocument(Uri uri,int request){
        if(importing)return;
        importing=true;status.setText("Importando para Downloads/HytaleMobile…");
        new Thread(()->{
            File dir=null;
            try{
                dir=newImportDirectory();
                if(request==PICK_FOLDER){
                    ArrayList<File> files=new ArrayList<>();
                    copyTree(uri,DocumentsContract.getTreeDocumentId(uri),dir,0,files);
                    runOnUiThread(()->{importing=false;refresh();if(!isFinishing()&&!isDestroyed())selectImportedExe(files);});
                }else{
                    String name=safeName(queryColumn(uri,OpenableColumns.DISPLAY_NAME));
                    String expected=request==PICK_EXE?".exe":".desktop";
                    if(!WindowsFiles.extension(name,expected))throw new IOException("Selecione um arquivo "+expected+".");
                    File file=new File(dir,name);copyDocument(uri,file);
                    if(request==PICK_EXE)WindowsFiles.architecture(file);
                    runOnUiThread(()->{importing=false;if(!isFinishing()&&!isDestroyed())try{selectPath(file.getAbsolutePath(),request);}catch(IOException e){error(e.getMessage());}});
                }
            }catch(Exception e){removePartial(dir);runOnUiThread(()->{importing=false;refresh();if(!isFinishing()&&!isDestroyed())error("Falha na importação: "+e.getMessage());});}
        },"local-game-import").start();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||(request!=PICK_EXE&&request!=PICK_SHORTCUT&&request!=PICK_FOLDER))return;
        Uri uri=data.getData();
        if(request==PICK_FOLDER){importDocument(uri,request);return;}
        try{
            String path=pathFromUri(uri);
            if(path!=null){selectPath(path,request);return;}
            if(request==PICK_SHORTCUT){importDocument(uri,request);return;}
            new AlertDialog.Builder(this).setTitle("Importar executável")
                .setMessage("O Android não disponibilizou o caminho original. Para manter DLLs e dados juntos, importe a pasta completa do jogo. Se o EXE for independente, você também pode copiá-lo sozinho.")
                .setPositiveButton("Importar pasta",(d,w)->pick(PICK_FOLDER))
                .setNeutralButton("Copiar somente EXE",(d,w)->importDocument(uri,request))
                .setNegativeButton("Cancelar",null).show();
        }catch(Exception e){error(e.getMessage());}
    }
    private void launchMac(){
        File root=getExternalFilesDir(null);
        if(root==null||!new File(root,"Client/Hytale.app/Contents/MacOS/HytaleClient").isFile()){
            error("Instalação macOS ARM64 não encontrada. Instale pelo launcher oficial ou copie os arquivos próprios para "+root);return;
        }
        Intent i=new Intent().setComponent(new ComponentName(getPackageName(),"org.hyprism.game.SetupActivity"));
        i.putExtra("org.hyprism.game.GAME_DIR",root.getAbsolutePath());i.putExtra("org.hyprism.game.ARGUMENTS",new String[0]);startActivity(i);
    }
    private boolean available(Intent i){
        ResolveInfo info=getPackageManager().resolveActivity(i,0);return info!=null&&info.activityInfo!=null&&info.activityInfo.exported&&info.activityInfo.enabled;
    }
    private void launchExe(){
        if(importing){error("A importação ainda está em andamento.");return;}
        if(exe.isEmpty()){pick(PICK_EXE);return;}
        try{WindowsFiles.architecture(new File(exe));}catch(IOException e){error(e.getMessage());return;}
        Intent i=new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.micewine.emu","com.micewine.emu.activities.MainActivity"));
        i.putExtra("exePath",exe);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if(!available(i)){error("MiceWine não está instalado ou não expõe a atividade. Para Winlator, use um atalho exportado.");return;}
        new AlertDialog.Builder(this).setTitle("Executar no MiceWine?").setMessage("O suporte direto depende da versão do MiceWine. Configure o runtime primeiro.\n\n"+exe).setNegativeButton("Cancelar",null).setPositiveButton("Executar",(d,w)->dispatch(i)).show();
    }
    private void dispatch(Intent i){
        try{startActivity(i);status.append("\nSolicitação enviada ao runtime externo; a execução não foi confirmada.");}
        catch(Exception e){error("Runtime recusou a solicitação: "+e.getMessage());}
    }
    private void launchShortcut(){
        if(shortcut.isEmpty()){pick(PICK_SHORTCUT);return;}
        if(!new File(shortcut).isFile()){error("Atalho não encontrado.");return;}
        ArrayList<Intent> candidates=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();
        for(String[] target:WINLATORS){
            Intent i=new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(target[0],target[1]));
            i.putExtra("shortcut_path",shortcut);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if(available(i)){candidates.add(i);labels.add(target[0]);}
        }
        if(candidates.isEmpty()){error("Nenhum Winlator com suporte a frontend encontrado. Abra o runtime manualmente.");return;}
        new AlertDialog.Builder(this).setTitle("Executar atalho em qual runtime?").setItems(labels.toArray(new String[0]),(d,w)->dispatch(candidates.get(w))).setNegativeButton("Cancelar",null).show();
    }
    private void openRuntime(){
        ArrayList<Intent> candidates=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();ArrayList<String> packages=new ArrayList<>();
        packages.add("com.micewine.emu");for(String[] target:WINLATORS)if(!packages.contains(target[0]))packages.add(target[0]);
        for(String pkg:packages){Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i!=null){candidates.add(i);labels.add(pkg);}}
        if(candidates.isEmpty()){error("Instale e configure um runtime Windows compatível primeiro.");return;}
        new AlertDialog.Builder(this).setTitle("Abrir runtime").setItems(labels.toArray(new String[0]),(d,w)->dispatch(candidates.get(w))).setNegativeButton("Cancelar",null).show();
    }
}
