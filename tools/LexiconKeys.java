import il.charuzim.app.HebrewPhonetics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.StringJoiner;

class LexiconKeys {
    public static void main(String[] args) throws Exception {
        var phonetics = HebrewPhonetics.INSTANCE;
        try (var reader = Files.newBufferedReader(Path.of(args[0]));
             var writer = Files.newBufferedWriter(Path.of(args[1]))) {
            for (String line; (line = reader.readLine()) != null; ) {
                var columns = line.split("\\t", -1);
                var pronunciation = columns[2].isEmpty() ? columns[0] : columns[2];
                var stress = columns[7].isEmpty() ? null : Integer.valueOf(columns[7]);
                var reading = phonetics.phonemize(pronunciation, stress);
                if (reading.getSyllables() == 0) continue;
                var fields = new StringJoiner("\t");
                fields.add(line.substring(0, line.lastIndexOf('\t')))
                    .add(Integer.toString(reading.getSyllables())).add(Integer.toString(reading.getStress()));
                for (boolean strict : new boolean[]{false, true}) {
                    var finalKeys = reading.keys(strict, false);
                    var stressedKeys = reading.keys(strict, true);
                    fields.add(finalKeys.getLoose()).add(finalKeys.getFull()).add(finalKeys.getRich())
                        .add(finalKeys.getStart()).add(Long.toString(finalKeys.getConsonants()))
                        .add(stressedKeys.getLoose()).add(stressedKeys.getFull());
                }
                var coda = reading.getCoda();
                fields.add(coda.isEmpty() ? "" : coda.substring(coda.length() - 1));
                var pattern = phonetics.importedPattern(columns[0]);
                fields.add(phonetics.shape(columns[0], columns[12])).add(Long.toString(phonetics.templateKey(pattern)));
                writer.write(fields.toString());
                writer.newLine();
            }
        }
    }
}
