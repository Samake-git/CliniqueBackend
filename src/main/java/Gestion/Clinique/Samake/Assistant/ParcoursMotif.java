package Gestion.Clinique.Samake.Assistant;

import Gestion.Clinique.Samake.Assistant.Dialogue.*;
import Gestion.Clinique.Samake.Assistant.EntityExtractor.Entites;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Repository.MotifConsultationRepository;
import Gestion.Clinique.Samake.Service.MotifConsultationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Création d'un motif de consultation (nom + prix) : nom → prix → confirmation → {@link MotifConsultationService}.
 * Mêmes droits que l'écran « Motifs de consultation » (ACCUEIL.MOTIFS). Un motif du même nom n'est jamais créé en double.
 */
@Component
@RequiredArgsConstructor
public class ParcoursMotif implements Parcours {
    static final String PERMISSION = "ACCUEIL.MOTIFS";
    /** « motif (de consultation) Consultation prénatale à 4000 » : le nom suit le mot motif/tarif et s'arrête au prix. */
    private static final Pattern NOM_APRES_MOTIF = Pattern.compile(
        "(?iu)\\b(?:motif|tarif)s?\\s+(?:de\\s+consultation\\s+|appel[ée]\\s+|nomm[ée]\\s+|:\\s*)?(?:«\\s*|\"\\s*)?"
        + "([\\p{L}][\\p{L}0-9'’ \\-]{1,59}?)\\s*(?:»|\")?\\s*(?=$|[,;.]|\\s(?:à|a|au|pour|prix|gratuit)(?=\\s|$)|\\s(?:de\\s+)?\\d)");
    private static final Pattern NOM_VALIDE = Pattern.compile("^[\\p{L}][\\p{L}0-9'’ \\-]{1,59}$");
    private static final Set<String> NOMS_VIDES = Set.of("de consultation", "consultation", "un", "une", "nouveau", "le", "la", "de",
        "des consultations", "c est sa que je vais creer", "que je vais creer");

    private final MotifConsultationService service;
    private final MotifConsultationRepository motifs;

    @Override public Intention intention() { return Intention.CREATE_MOTIF; }

    @Override public boolean autorise(Contexte u) { return u.peut(ModuleStructure.ACCUEIL, PERMISSION); }

    @Override public boolean sensible() { return true; }

    @Override
    public Reponse avancer(Session s, String texte, Entites e, Contexte u) {
        if (texte != null && !(e != null && e.suspect())) {
            if ("nom".equals(s.attente)) {
                String nom = nomDepuisReponse(texte);
                if (nom == null) return Reponse.simple(Etat.QUESTION, intention(),
                    "Je n'ai pas compris le nom. Écrivez seulement le nom du motif, par exemple « Consultation générale ».");
                s.valeurs.put("nom", nom);
                if (s.valeur("prix") == null) { Long p = Saisies.montant(texte); if (p != null) s.valeurs.put("prix", p); }
            } else if ("prix".equals(s.attente)) {
                Long prix = Saisies.montant(texte);
                if (prix == null) return Reponse.simple(Etat.QUESTION, intention(),
                    "Indiquez le prix en chiffres, par exemple « 5000 » (ou « gratuit »).");
                s.valeurs.put("prix", prix);
            } else {
                String nom = nomDansDemande(texte);
                if (nom != null) s.valeurs.put("nom", nom);
                Long prix = Saisies.montant(texte);
                if (prix != null) s.valeurs.put("prix", prix);
            }
        }
        s.attente = null;
        String nom = s.valeur("nom");
        if (nom == null) {
            s.attente = "nom";
            return Reponse.simple(Etat.QUESTION, intention(),
                "Quel est le nom du nouveau motif de consultation ? Par exemple « Consultation générale » ou « Consultation prénatale ».");
        }
        Optional<MotifConsultation> existant = memeNom(nom);
        if (existant.isPresent()) {
            return new Reponse(Etat.TERMINE, intention(), null, "Le motif « " + existant.get().getNom() + " » existe déjà, au prix de "
                + Math.round(existant.get().getPrix()) + " FCFA. Pour changer son prix, ouvrez « Motifs de consultation ».",
                List.of(), null, Map.of(), "/motifconsultation");
        }
        if (s.valeur("prix") == null) {
            s.attente = "prix";
            return Reponse.simple(Etat.QUESTION, intention(), "Quel est le prix de « " + nom + " » en FCFA ?");
        }
        s.etape = Etape.CONFIRMATION;
        s.jeton = Jetons.nouveau();
        Map<String, Object> resume = new LinkedHashMap<>();
        resume.put("motif", nom);
        resume.put("prix", s.valeur("prix"));
        return new Reponse(Etat.CONFIRMATION, intention(), null,
            "Créer le motif de consultation « " + nom + " » au prix de " + s.valeur("prix") + " FCFA ?", List.of(), s.jeton, resume, null);
    }

    @Override
    public Reponse choisir(Session s, Option choisie, Contexte u) { return avancer(s, null, null, u); }

    @Override
    public Reponse executer(Session s, Contexte u) {
        String nom = s.valeur("nom");
        if (memeNom(nom).isPresent())
            return Reponse.simple(Etat.REFUSE, intention(), "Le motif « " + nom + " » vient d'être créé par quelqu'un d'autre.");
        MotifConsultation m = new MotifConsultation();
        m.setNom(nom);
        m.setPrix(s.<Long>valeur("prix"));
        m.setDescription("");
        try {
            MotifConsultation cree = service.ajouterMotifConsultation(m);
            Map<String, Object> resultat = new LinkedHashMap<>();
            resultat.put("motifId", cree.getId());
            resultat.put("motif", cree.getNom());
            resultat.put("prix", Math.round(cree.getPrix()));
            if (Boolean.TRUE.equals(s.valeur("puisTicket"))) {
                s.suite = Intention.CREATE_CONSULTATION;
                for (String cle : List.of("patientId", "patientLibelle", "telephone", "texteDemande"))
                    if (s.valeur(cle) != null) s.valeursSuite.put(cle, s.valeur(cle));
            }
            return new Reponse(Etat.TERMINE, intention(), null, "Motif « " + cree.getNom() + " » créé (" + Math.round(cree.getPrix())
                + " FCFA). Il est maintenant proposé sur les tickets.", List.of(), null, resultat, "/motifconsultation");
        } catch (Exception ex) {
            throw new IllegalStateException("La création du motif a échoué.", ex);
        }
    }

    private Optional<MotifConsultation> memeNom(String nom) {
        String cle = TexteNormalise.plat(nom);
        return motifs.findAll().stream().filter(m -> TexteNormalise.plat(m.getNom()).equals(cle)).findFirst();
    }

    static String nomDansDemande(String texte) {
        Matcher m = NOM_APRES_MOTIF.matcher(texte);
        while (m.find()) {
            String nom = propre(m.group(1));
            if (nom != null) return nom;
        }
        return null;
    }

    /** Réponse à « Quel est le nom ? » : tout le message, sans le prix éventuel (« Consultation de nuit 7500 »). */
    static String nomDepuisReponse(String texte) {
        String sansPrix = texte.replaceAll("(?i)\\s*(?:à|a|au prix de|pour|prix)?\\s*\\d[\\d  .]*\\s*(?:f|fcfa|francs?|cfa)?\\s*$", "")
            .replaceAll("[«»\"]", "").strip();
        return propre(sansPrix);
    }

    private static String propre(String brut) {
        if (brut == null) return null;
        String nom = brut.strip().replaceAll("\\s+", " ");
        if (nom.length() < 3 || !NOM_VALIDE.matcher(nom).matches() || NOMS_VIDES.contains(TexteNormalise.plat(nom))) return null;
        if (TexteNormalise.plat(nom).matches("(c est|que|qui|je|on|il|nous)\\b.*")) return null;
        return Character.toUpperCase(nom.charAt(0)) + nom.substring(1);
    }
}
