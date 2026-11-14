package dev.kestrel.chessoverlay;

import android.content.Context;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

/** Runs the actual ARM64 Stockfish UCI engine compiled by the build workflow. */
public final class UciEngine {
    private UciEngine() {}
    public static String bestMove(Context context, String fullFen) throws Exception {
        File binary = new File(context.getApplicationInfo().nativeLibraryDir, "libstockfish.so");
        if(!binary.exists()) throw new IllegalStateException("Stockfish não incluído no APK. Compile via GitHub Actions.");
        Process process = null;
        try {
            process = new ProcessBuilder(binary.getAbsolutePath())
                .redirectErrorStream(true).start();
            try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(
                    process.getOutputStream(), StandardCharsets.UTF_8));
                 BufferedReader in = new BufferedReader(new InputStreamReader(
                    process.getInputStream(), StandardCharsets.UTF_8))) {
                out.write("uci\nsetoption name Threads value 2\nsetoption name Hash value 24\n" +
                    "isready\nposition fen " + fullFen + "\ngo movetime 1100\n");
                out.flush();
                String line;
                while((line=in.readLine())!=null) {
                    if(line.startsWith("bestmove ")) {
                        String[] tokens=line.trim().split("\\s+");
                        if(tokens.length>=2 && !"(none)".equals(tokens[1])) return tokens[1];
                        throw new IllegalStateException("Sem lance legal para esta posição");
                    }
                }
            }
            throw new IllegalStateException("Stockfish encerrou sem responder");
        } finally {
            if(process!=null) process.destroyForcibly();
        }
    }
}
