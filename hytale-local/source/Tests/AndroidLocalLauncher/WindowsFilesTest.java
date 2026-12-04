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
