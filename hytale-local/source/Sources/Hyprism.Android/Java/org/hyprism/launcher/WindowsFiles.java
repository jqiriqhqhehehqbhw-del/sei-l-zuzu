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
