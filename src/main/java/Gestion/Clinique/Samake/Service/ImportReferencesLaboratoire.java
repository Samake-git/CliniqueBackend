package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Model.ReferenceLaboratoire.TypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ImportReferencesLaboratoire {
    public static final String ENTETE = "parametre;type;unite;contexte;borne_basse;borne_haute;critique_basse;critique_haute;attendu;reference_textuelle;source";
    private static final int LIMITE = 64 * 1024;

    private ImportReferencesLaboratoire() {}

    public static List<Ligne> lire(MultipartFile fichier) throws IOException {
        if (fichier.isEmpty() || fichier.getSize() > LIMITE) {
            throw invalide("Choisissez un fichier CSV non vide de 64 Kio maximum.");
        }
        String contenu;
        try {
            contenu = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(fichier.getBytes())).toString();
        } catch (java.nio.charset.CharacterCodingException exception) {
            throw invalide("Le fichier doit être enregistré en CSV UTF-8.");
        }
        if (contenu.startsWith("\uFEFF")) contenu = contenu.substring(1);
        String[] lignes = contenu.split("\\R", -1);
        if (!cellules(lignes[0], 1).equals(List.of(ENTETE.split(";")))) {
            throw invalide("Ligne 1 · utilisez les colonnes du modèle CSV, dans le même ordre et séparées par des points-virgules.");
        }
        List<Ligne> resultats = new ArrayList<>();
        for (int i = 1; i < lignes.length; i++) {
            if (lignes[i].isBlank()) continue;
            int numero = i + 1;
            List<String> champs = cellules(lignes[i], numero);
            if (champs.size() != 11) throw invalide("Ligne " + numero + " · 11 colonnes attendues.");
            TypeReference type = switch (champs.get(1).toUpperCase(Locale.ROOT)) {
                case "QUANTITATIVE" -> TypeReference.QUANTITATIVE;
                case "QUALITATIVE" -> TypeReference.QUALITATIVE;
                case "TEXTE" -> null;
                default -> throw invalide("Ligne " + numero + " · utilisez QUANTITATIVE, QUALITATIVE ou TEXTE.");
            };
            boolean chiffres = champs.subList(4, 8).stream().anyMatch(s -> !s.isBlank());
            if ((type != TypeReference.QUANTITATIVE && chiffres)
                    || (type != TypeReference.QUALITATIVE && !champs.get(8).isBlank())
                    || (type != null && !champs.get(9).isBlank())) {
                throw invalide("Ligne " + numero + " · les colonnes renseignées ne correspondent pas au type choisi.");
            }
            resultats.add(new Ligne(numero, new ReferenceLaboratoire(champs.get(0), champs.get(2), champs.get(9),
                    champs.get(3), type, champs.get(4), champs.get(5), champs.get(6), champs.get(7), champs.get(8), champs.get(10))));
            if (resultats.size() > 50) throw invalide("Le fichier doit contenir au maximum 50 références.");
        }
        if (resultats.isEmpty()) throw invalide("Le fichier ne contient aucune référence.");
        return resultats;
    }

    private static List<String> cellules(String ligne, int numero) {
        List<String> resultat = new ArrayList<>();
        int position = 0;
        do {
            var champ = new StringBuilder();
            if (position < ligne.length() && ligne.charAt(position) == '"') {
                position++;
                boolean ferme = false;
                while (position < ligne.length()) {
                    char caractere = ligne.charAt(position++);
                    if (caractere != '"') champ.append(caractere);
                    else if (position < ligne.length() && ligne.charAt(position) == '"') {
                        champ.append('"');
                        position++;
                    } else {
                        ferme = true;
                        break;
                    }
                }
                if (!ferme || (position < ligne.length() && ligne.charAt(position) != ';')) {
                    throw invalide("Ligne " + numero + " · guillemets mal fermés ou retour à la ligne dans une cellule.");
                }
            } else {
                while (position < ligne.length() && ligne.charAt(position) != ';') {
                    char caractere = ligne.charAt(position++);
                    if (caractere == '"') throw invalide("Ligne " + numero + " · guillemet inattendu.");
                    champ.append(caractere);
                }
            }
            resultat.add(champ.toString().strip());
            if (position == ligne.length()) return resultat;
            position++;
        } while (position <= ligne.length());
        return resultat;
    }

    private static ResponseStatusException invalide(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record Ligne(int numero, ReferenceLaboratoire reference) {}
}
