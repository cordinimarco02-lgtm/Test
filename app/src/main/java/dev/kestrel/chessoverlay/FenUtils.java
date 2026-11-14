package dev.kestrel.chessoverlay;

public final class FenUtils {
    private FenUtils() {}

    public static String fullFen(String board, char turn) {
        if (board == null) throw new IllegalArgumentException("Posição ausente");
        String[] ranks = board.split("/", -1);
        if (ranks.length != 8) throw new IllegalArgumentException("FEN precisa de oito fileiras");
        int whiteKings = 0, blackKings = 0;
        for (String rank : ranks) {
            int files = 0;
            for (char c : rank.toCharArray()) {
                if (c >= '1' && c <= '8') files += c - '0';
                else if ("PNBRQKpnbrqk".indexOf(c) >= 0) {
                    files++;
                    if (c == 'K') whiteKings++;
                    if (c == 'k') blackKings++;
                } else throw new IllegalArgumentException("Peça FEN desconhecida: " + c);
            }
            if (files != 8) throw new IllegalArgumentException("Fileira não possui oito casas");
        }
        if (whiteKings != 1 || blackKings != 1)
            throw new IllegalArgumentException("A posição exige um rei de cada cor");
        if (turn != 'w' && turn != 'b') throw new IllegalArgumentException("Turno inválido");
        // Sem histórico das jogadas não se podem deduzir direitos de roque/en passant.
        return board + " " + turn + " - - 0 1";
    }
    public static String parseFenInput(String input, char defaultTurn) {
        if(input==null || input.trim().isEmpty())
            throw new IllegalArgumentException("Digite a posição FEN");
        String[] parts=input.trim().split("\\s+");
        if(parts.length==1) return fullFen(parts[0],defaultTurn);
        if(parts.length!=6) throw new IllegalArgumentException(
            "FEN completo precisa de 6 campos, ou use só o tabuleiro");
        char turn=parts[1].length()==1 ? parts[1].charAt(0) : '?';
        fullFen(parts[0],turn);
        if(!parts[2].matches("-|[KQkq]{1,4}"))
            throw new IllegalArgumentException("Direitos de roque inválidos");
        if(!parts[3].matches("-|[a-h][36]"))
            throw new IllegalArgumentException("En passant inválido");
        int half=Integer.parseInt(parts[4]);
        int full=Integer.parseInt(parts[5]);
        if(half<0 || full<1) throw new IllegalArgumentException("Contadores FEN inválidos");
        return String.join(" ",parts);
    }
    public static String startingPosition() {
        return "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR";
    }
    public static int[] uciToBoardIndex(String move, boolean blackBottom) {
        if (move == null || move.length() < 4) throw new IllegalArgumentException("Lance inválido");
        int f1=move.charAt(0)-'a', r1=move.charAt(1)-'1';
        int f2=move.charAt(2)-'a', r2=move.charAt(3)-'1';
        if (f1<0 || f1>7 || f2<0 || f2>7 || r1<0 || r1>7 || r2<0 || r2>7)
            throw new IllegalArgumentException("Casa inválida");
        return blackBottom ? new int[]{7-f1,r1,7-f2,r2} :
                             new int[]{f1,7-r1,f2,7-r2};
    }
}
