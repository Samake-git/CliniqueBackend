package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Patient;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * Accès des patients à l'application mobile, pensé pour le Mali : beaucoup n'ont pas d'e-mail mais ont un téléphone.
 * L'identifiant est le numéro de téléphone (chiffres seuls), le mot de passe est provisoire et doit être changé à la
 * première connexion. Sans e-mail, une adresse technique en « .invalid » sert de clé interne et n'est jamais affichée.
 */
@Service
public class AccesPortailPatient {
    public static final String DOMAINE_TECHNIQUE = "@patient.keneyaso.invalid";
    private static final String LETTRES = "abcdefghjkmnpqrstuvwxyz";
    private static final String CHIFFRES = "23456789";
    private static final SecureRandom HASARD = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encodeur;

    public AccesPortailPatient(JdbcTemplate jdbc, PasswordEncoder encodeur) {
        this.jdbc = jdbc;
        this.encodeur = encodeur;
    }

    /** Identifiant et mot de passe provisoire remis au patient, sur la fiche d'accès imprimée. */
    public record Acces(String identifiant, String motDePasse) {}

    public static boolean emailTechnique(String email) {
        return email == null || email.isBlank() || email.toLowerCase(Locale.ROOT).endsWith(".invalid");
    }

    /** Chiffres du téléphone, sans indicatif du Mali : « +223 76 12 34 56 » devient « 76123456 ». */
    public static String chiffres(String telephone) {
        if (telephone == null) return "";
        String chiffres = telephone.replaceAll("\\D", "");
        if (chiffres.startsWith("00223") && chiffres.length() > 10) chiffres = chiffres.substring(5);
        else if (chiffres.startsWith("223") && chiffres.length() == 11) chiffres = chiffres.substring(3);
        return chiffres;
    }

    /**
     * Identifiant libre dans toute la plateforme (la connexion se fait avant de connaître l'établissement) :
     * le téléphone, puis « téléphone-2 », « -3 »… quand plusieurs membres d'une famille partagent le même numéro.
     */
    public String identifiantLibre(String telephone, String numeroDossier, Long patientId) {
        String base = chiffres(telephone);
        if (base.length() < 6) {
            base = numeroDossier != null && !numeroDossier.isBlank() ? numeroDossier.toLowerCase(Locale.ROOT)
                    : "patient" + (patientId == null ? "" : patientId);
        }
        String candidat = base;
        for (int i = 2; pris(candidat, patientId); i++) candidat = base + "-" + i;
        return candidat;
    }

    private boolean pris(String identifiant, Long patientId) {
        String requete = "select count(*) from utilisateur where (lower(username) = lower(?) or lower(email) = lower(?))";
        Integer nombre = patientId == null ? jdbc.queryForObject(requete, Integer.class, identifiant, identifiant)
                : jdbc.queryForObject(requete + " and id <> ?", Integer.class, identifiant, identifiant, patientId);
        return nombre != null && nombre > 0;
    }

    /** Mot de passe facile à dicter et à recopier : quatre lettres, un tiret, quatre chiffres (sans 0, 1, l, i, o). */
    public static String motDePasseProvisoire() {
        StringBuilder mot = new StringBuilder();
        for (int i = 0; i < 4; i++) mot.append(LETTRES.charAt(HASARD.nextInt(LETTRES.length())));
        mot.append('-');
        for (int i = 0; i < 4; i++) mot.append(CHIFFRES.charAt(HASARD.nextInt(CHIFFRES.length())));
        return mot.toString();
    }

    /**
     * Donne (ou redonne) l'accès : identifiant au téléphone s'il manque ou était technique, adresse technique sans
     * e-mail réel, nouveau mot de passe provisoire à changer dès la première connexion.
     */
    public Acces ouvrir(Patient patient) {
        String identifiant = patient.getUsername();
        if (identifiant == null || identifiant.isBlank() || emailTechnique(identifiant) || pris(identifiant, patient.getId())) {
            identifiant = identifiantLibre(patient.getPhone(), patient.getNumeroDossier(), patient.getId());
            patient.setUsername(identifiant);
        }
        if (emailTechnique(patient.getEmail())) patient.setEmail(identifiant + DOMAINE_TECHNIQUE);
        String motDePasse = motDePasseProvisoire();
        patient.setPassword(encodeur.encode(motDePasse));
        patient.setMotDePasseProvisoire(true);
        return new Acces(identifiant, motDePasse);
    }
}
