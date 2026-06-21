private static List<String> parseCommand(String input) {
    List<String> args = new ArrayList<>();
    StringBuilder current = new StringBuilder();

    boolean inSingleQuotes = false;
    boolean inDoubleQuotes = false;

    for (int i = 0; i < input.length(); i++) {
        char ch = input.charAt(i);

        // Backslash escaping (outside quotes only)
        if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes) {
            if (i + 1 < input.length()) {
                current.append(input.charAt(i + 1));
                i++;
            }
            continue;
        }

        // Single quotes
        if (ch == '\'' && !inDoubleQuotes) {
            inSingleQuotes = !inSingleQuotes;
            continue;
        }

        // Double quotes
        if (ch == '"' && !inSingleQuotes) {
            inDoubleQuotes = !inDoubleQuotes;
            continue;
        }

        // Argument separator
        if (!inSingleQuotes && !inDoubleQuotes && Character.isWhitespace(ch)) {
            if (current.length() > 0) {
                args.add(current.toString());
                current.setLength(0);
            }
            continue;
        }

        current.append(ch);
    }

    if (current.length() > 0) {
        args.add(current.toString());
    }

    return args;
}