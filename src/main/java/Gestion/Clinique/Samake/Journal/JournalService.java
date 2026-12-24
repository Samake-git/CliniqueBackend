package Gestion.Clinique.Samake.Journal;

import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Écrit le journal d'activité. L'auteur est la personne connectée ; une écriture ratée n'annule jamais l'action. */
@Service
public class JournalService {
    public static final String PATIENT = "PATIENT", TICKET = "TICKET", COMPTE = "COMPTE";
    private static final Logger LOG = LoggerFactory.getLogger(JournalService.class);
    private final JournalActiviteRepository journal;

    public JournalService(JournalActiviteRepository journal) { this.journal = journal; }

    @Transactional(propagation = Propagation.REQUIRED)
    public void tracer(String objet, Long objetId, String action, String detail) {
        tracerPar(connecte(), objet, objetId, action, detail);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void tracerPar(Utilisateur auteur, String objet, Long objetId, String action, String detail) {
        if (objetId == null) return;
        try {
            journal.save(new JournalActivite(auteur == null ? null : auteur.getId(), nom(auteur),
                auteur == null || auteur.getRoleType() == null ? null : auteur.getRoleType().getNom(), objet, objetId, action, detail));
        } catch (RuntimeException erreur) {
            if (Gestion.Clinique.Samake.HorsLigne.BaseArretee.enCause(erreur)) throw erreur; // la saisie entière sera renvoyée par le poste
            LOG.warn("Journal d'activité non écrit ({} {} {})", objet, objetId, action, erreur);
        }
    }

    public static String nom(Utilisateur u) {
        if (u == null) return "Système";
        String nom = ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).strip();
        return nom.isEmpty() ? u.getUsername() : nom;
    }

    public static Utilisateur connecte() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Utilisateur u ? u : null;
    }

    /** Ce qu'on affiche d'une fiche patient (identité et coordonnées), pour dire ce qui a changé. */
    public static Map<String, String> fiche(Patient p) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("Nom", p.getNom());
        f.put("Prénom", p.getPrenom());
        f.put("Téléphone", p.getPhone());
        f.put("E-mail", Gestion.Clinique.Samake.Service.AccesPortailPatient.emailTechnique(p.getEmail()) ? null : p.getEmail());
        f.put("Identifiant", p.getUsername());
        f.put("Sexe", p.getSexe());
        f.put("Adresse", p.getAdresse());
        f.put("Date de naissance", p.getDateNaissance() == null ? null : p.getDateNaissance().toString());
        f.put("Profession", p.getProfession());
        f.put("Contact d'urgence", p.getContactUrgenceNom());
        f.put("Téléphone du contact", p.getContactUrgenceTelephone());
        f.put("Lien du contact", p.getContactUrgenceLien());
        f.put("Groupe sanguin", p.getGroupeSanguin());
        f.put("Poids", p.getPoids());
        f.put("Ethnie", p.getEthenie());
        f.put("Photo", p.getPhotos() == null ? null : String.valueOf(p.getPhotos().getId()));
        return f;
    }

    /** « Téléphone : 70 00 00 00 → 76 11 22 33 ; Adresse : (vide) → Bamako ». Vide si rien n'a changé. */
    public static String differences(Map<String, String> avant, Map<String, String> apres) {
        List<String> lignes = new ArrayList<>();
        apres.forEach((champ, valeur) -> {
            String a = vide(avant.get(champ)), b = vide(valeur);
            if (Objects.equals(a, b)) return;
            if ("Photo".equals(champ)) lignes.add("Photo changée");
            else lignes.add(champ + " : " + (a == null ? "(vide)" : a) + " → " + (b == null ? "(vide)" : b));
        });
        return String.join(" ; ", lignes);
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    public static String heure(java.util.Date d) { return d == null ? "" : new SimpleDateFormat("dd/MM/yyyy HH:mm").format(d); }
}
