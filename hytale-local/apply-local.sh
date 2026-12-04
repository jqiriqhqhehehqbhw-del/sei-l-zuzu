#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$1"
python3 - <<'PY'
from pathlib import Path
p=Path("Sources/Hyprism.Android/Hyprism.Android.csproj")
s=p.read_text().replace("<ApplicationVersion>100</ApplicationVersion>","<ApplicationVersion>101</ApplicationVersion>").replace("<ApplicationDisplayVersion>1.0.0</ApplicationDisplayVersion>","<ApplicationDisplayVersion>1.0.1-local</ApplicationDisplayVersion>")
p.write_text(s)
p=Path("Sources/Hyprism.Android/MainActivity.cs")
s=p.read_text().replace("MainLauncher = true,", 'Name = "org.hyprism.launcher.MainActivity",\n    MainLauncher = false,\n    Exported = false,').replace("LaunchMode.SingleTask","LaunchMode.SingleTop")
p.write_text(s)
p=Path("Sources/Hyprism.Android/Properties/AndroidManifest.xml")
s=p.read_text().replace('  <application ', '  <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />\n  <application ',1)
s=s.replace('    <activity android:name="org.hyprism.game.SetupActivity"', '''    <activity android:name="org.hyprism.launcher.LocalLauncherActivity"
        android:exported="true" android:launchMode="singleTop"
        android:screenOrientation="sensorLandscape"
        android:theme="@android:style/Theme.Material.NoActionBar">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>
    <activity android:name="org.hyprism.game.SetupActivity"''',1)
p.write_text(s)
PY
d=Sources/Hyprism.Android/Java/org/hyprism/launcher
mkdir -p "$d" Tests/AndroidLocalLauncher
cat > "$d/WindowsFiles.java" <<'JAVA'
// Copyright (C) 2026 Hyprism Launcher contributors
// SPDX-License-Identifier: GPL-3.0-only
package org.hyprism.launcher;
import java.io.*;
import java.util.Locale;
final class WindowsFiles {
    private WindowsFiles() {}
    static String sharedPath(String root, String documentId) throws IOException {
        if (documentId == null || !documentId.startsWith("primary:"))
            throw new IOException("Selecione um arquivo no armazenamento interno compartilhado.");
        return inside(root, new File(root, documentId.substring(8)));
    }
    static String inside(String root, File file) throws IOException {
        String base = new File(root).getCanonicalPath();
        String path = file.getCanonicalPath();
        if (!path.startsWith(base + File.separator) || path.contains("\n") || path.contains("\r"))
            throw new IOException("Caminho fora do armazenamento compartilhado.");
        return path;
    }
    static String architecture(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            if (in.length() < 64 || in.readUnsignedByte() != 0x4d || in.readUnsignedByte() != 0x5a)
                throw new IOException("O arquivo não é um executável PE do Windows.");
            in.seek(60);
            long offset = Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()));
            if (offset < 64 || offset > in.length() - 6) throw new IOException("Cabeçalho PE inválido.");
            in.seek(offset);
            if (in.readInt() != 0x50450000) throw new IOException("Assinatura PE inválida.");
            int machine = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            switch (machine) {
                case 0x8664: return "x86-64";
                case 0x014c: return "x86 (32 bits)";
                case 0xaa64: return "ARM64";
                default: throw new IOException(String.format(Locale.ROOT, "Arquitetura PE desconhecida: 0x%04x", machine));
            }
        }
    }
    static boolean extension(String path, String suffix) {
        return path != null && path.toLowerCase(Locale.ROOT).endsWith(suffix);
    }
}
JAVA
cat > "$d/LocalLauncherActivity.java" <<'JAVA'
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
import android.widget.*;
import java.io.*;
import java.util.ArrayList;

public final class LocalLauncherActivity extends Activity {
    private static final int PICK_EXE=31,PICK_SHORTCUT=32,STORAGE_REQUEST=33;
    private int pendingPick;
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
        if(checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)!=PackageManager.PERMISSION_GRANTED){
            pendingPick=request;requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE},STORAGE_REQUEST);return;
        }showPicker(request);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request!=STORAGE_REQUEST)return;
        int p=pendingPick;pendingPick=0;
        if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED){if(p==PICK_EXE||p==PICK_SHORTCUT)showPicker(p);}
        else error("Permita a leitura do armazenamento.");
    }
    private void showPicker(int request){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivityForResult(i,request);
    }
    private String pathFromUri(Uri uri)throws IOException{
        String root=Environment.getExternalStorageDirectory().getAbsolutePath();
        if("file".equals(uri.getScheme()))return WindowsFiles.inside(root,new File(uri.getPath()));
        if(DocumentsContract.isDocumentUri(this,uri)){
            String id=DocumentsContract.getDocumentId(uri);
            if("com.android.externalstorage.documents".equals(uri.getAuthority()))return WindowsFiles.sharedPath(root,id);
            if("com.android.providers.downloads.documents".equals(uri.getAuthority())&&id.startsWith("raw:"))return WindowsFiles.inside(root,new File(id.substring(4)));
        }throw new IOException("Abra o armazenamento interno pelo menu lateral. O runtime precisa do caminho real da pasta do jogo.");
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||(request!=PICK_EXE&&request!=PICK_SHORTCUT))return;
        try{
            String path=pathFromUri(data.getData());String expected=request==PICK_EXE?".exe":".desktop";
            if(!WindowsFiles.extension(path,expected))throw new IOException("Selecione um arquivo "+expected+".");
            if(request==PICK_EXE){String arch=WindowsFiles.architecture(new File(path));exe=path;prefs.edit().putString("exe",path).apply();refresh();status.append("\nArquitetura: "+arch);}
            else{shortcut=path;prefs.edit().putString("shortcut",path).apply();refresh();}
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
JAVA
cat > Tests/AndroidLocalLauncher/WindowsFilesTest.java <<'JAVA'
// SPDX-License-Identifier: GPL-3.0-only
package org.hyprism.launcher;
import java.io.*;
import java.nio.file.*;
public final class WindowsFilesTest {
    private static int assertions;
    private static void equal(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);assertions++;}
    interface Checked{void run()throws IOException;}
    private static void rejects(Checked c)throws Exception{try{c.run();}catch(IOException expected){assertions++;return;}throw new AssertionError("Expected IOException");}
    private static File pe(Path dir,int machine)throws IOException{
        File file=Files.createTempFile(dir,"test-",".exe").toFile();
        try(RandomAccessFile out=new RandomAccessFile(file,"rw")){out.writeShort(0x4d5a);out.seek(60);out.writeInt(Integer.reverseBytes(128));out.seek(128);out.writeInt(0x50450000);out.writeShort(Short.reverseBytes((short)machine));}
        return file;
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("hyprism-test");
        try{
            equal(WindowsFiles.architecture(pe(root,0x8664)),"x86-64");equal(WindowsFiles.architecture(pe(root,0x14c)),"x86 (32 bits)");equal(WindowsFiles.architecture(pe(root,0xaa64)),"ARM64");
            rejects(()->WindowsFiles.architecture(pe(root,0x1111)));
            File empty=Files.createTempFile(root,"bad-",".exe").toFile();rejects(()->WindowsFiles.architecture(empty));
            try(RandomAccessFile bad=new RandomAccessFile(empty,"rw")){bad.writeShort(0x4d5a);bad.seek(60);bad.writeInt(-1);}
            rejects(()->WindowsFiles.architecture(empty));
            equal(WindowsFiles.sharedPath(root.toString(),"primary:Download/Game.exe"),root.resolve("Download/Game.exe").toString());
            rejects(()->WindowsFiles.sharedPath(root.toString(),"primary:../Game.exe"));rejects(()->WindowsFiles.sharedPath(root.toString(),"other:Game.exe"));
            equal(WindowsFiles.extension("GAME.EXE",".exe"),true);equal(WindowsFiles.extension("GAME.EXE.txt",".exe"),false);
            System.out.println("PASS: "+assertions+" assertions");
        }finally{try(var walk=Files.walk(root)){walk.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try{Files.delete(p);}catch(IOException e){throw new UncheckedIOException(e);}});}}
    }
}
JAVA
cat > Tests/AndroidLocalLauncher/run.sh <<'SH'
#!/bin/sh
set -eu
root="$(cd "$(dirname "$0")/../.." && pwd)"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac --release 11 -d "$out" "$root/Sources/Hyprism.Android/Java/org/hyprism/launcher/WindowsFiles.java" "$root/Tests/AndroidLocalLauncher/WindowsFilesTest.java"
java -cp "$out" org.hyprism.launcher.WindowsFilesTest
SH
cat > Scripts/build-android-local.sh <<'SH'
#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${JAVA_HOME:?Set JAVA_HOME}"
mkdir -p "$HOME/.android"
if [ ! -f "$HOME/.android/debug.keystore" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -noprompt -keystore "$HOME/.android/debug.keystore" -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -keysize 2048 -validity 10000
fi
sh "$root/Tests/AndroidLocalLauncher/run.sh"
loader="$root/Sources/Hyprism.MachOLoader"
sh "$loader/deps.sh"
sh "$loader/build.sh"
sh "$loader/server/fetch-jdk.sh" "$JAVA_HOME"
sh "$loader/server/build-natives.sh"
sh "$loader/android/build-bundle.sh"
dotnet publish "$root/Sources/Hyprism.Android/Hyprism.Android.csproj" -c Release -p:AndroidSdkDirectory="$ANDROID_HOME" -p:JavaSdkDirectory="$JAVA_HOME"
find "$root/Sources/Hyprism.Android/bin/Release" -name '*Signed.apk' -print
SH
cat > LOCAL-LAUNCHER-PTBR.md <<'MD'
# HytaleMobile 1.0.1 Local (experimental)
Base original GPL-3.0-only, revisão aecf35f63c341d1f8878af21774a24577dda9b28. O launcher local não inclui o jogo nem altera a autenticação do cliente. A versão Windows requer um runtime externo instalado e configurado. Winlator: exporte um atalho .desktop via Export for Frontend; MiceWine: seleção de .exe experimental. O modo ARM64 macOS usa a instalação local no diretório padrão do app. Compatibilidade com Hytale Windows não testada. O APK usa assinatura debug; faça backup antes de mudar de assinatura.
MD
