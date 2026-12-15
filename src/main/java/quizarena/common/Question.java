package quizarena.common;

/** A multiple-choice question with four options (A-D). */
public final class Question {

    private final int id;
    private final String text;
    private final String[] options;
    private final char correct;
    private final String category;

    public Question(int id, String text, String a, String b, String c, String d, char correct, String category) {
        char up = Character.toUpperCase(correct);
        if (up < 'A' || up > 'D') {
            throw new IllegalArgumentException("correct answer must be A-D, got " + correct);
        }
        this.id = id;
        this.text = text;
        this.options = new String[]{a, b, c, d};
        this.correct = up;
        this.category = category == null ? "General" : category;
    }

    public int getId() {
        return id;
    }

    public String getText() {
        return text;
    }

    /** @param index 0..3 */
    public String getOption(int index) {
        return options[index];
    }

    public char getCorrect() {
        return correct;
    }

    public String getCategory() {
        return category;
    }

    public boolean isCorrect(String letter) {
        return letter != null && letter.trim().length() == 1
                && Character.toUpperCase(letter.trim().charAt(0)) == correct;
    }
}
