package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Dossier.SecretMedical;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import Gestion.Clinique.Samake.Soins.ConsigneSoin.Etat;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Consignes de soins du médecin, dites ou écrites. Un médecin pressé enregistre sa voix ; l'équipe l'écoute, confirme
 * qu'elle a compris (ou demande une précision) et note que le soin est fait. Elle ne remplace pas le plan de traitement :
 * un médicament s'y écrit toujours avec sa dose, pour être tracé, sorti du stock et facturé.
 */
@Service
@Transactional(readOnly = true)
public class ConsignesSoinService {
    static final int TAILLE_MAX = 3 * 1024 * 1024;
    static final int DUREE_MAX = 300;
    private static final Set<Etat> A_SUIVRE = EnumSet.of(Etat.A_ECOUTER, Etat.A_PRECISER, Etat.COMPRISE);
    private static final Duration FAITES_VISIBLES = Duration.ofHours(24);

    private final ConsigneSoinRepository consignes;
    private final ConsigneSoinAudioRepository sons;
    private final ConsigneSoinMessageRepository messages;
    private final ConsigneSoinMessageAudioRepository sonsMessages;
    private final PatientRepository patients;
    private final SejourRepository sejours;
    private final SecretMedical secret;

    public ConsignesSoinService(ConsigneSoinRepository consignes, ConsigneSoinAudioRepository sons, ConsigneSoinMessageRepository messages,
                                ConsigneSoinMessageAudioRepository sonsMessages, PatientRepository patients, SejourRepository sejours, SecretMedical secret) {
        this.consignes = consignes;
        this.sons = sons;
        this.messages = messages;
        this.sonsMessages = sonsMessages;
        this.patients = patients;
        this.sejours = sejours;
        this.secret = secret;
    }

    // ---------------------------------------------------------------- Lecture

    /** À écouter, à préciser ou à faire, puis celles faites depuis moins de 24 heures. */
    public List<VueConsigne> aSuivre() {
        return visibles(consignes.aSuivre(A_SUIVRE, Etat.FAITE, Instant.now().minus(FAITES_VISIBLES), secret.lecteur(), PageRequest.of(0, 300)));
    }

    public List<VueConsigne> duPatient(Long patientId) {
        return visibles(consignes.duPatient(patientId, PageRequest.of(0, 100)));
    }

    /** Le son en base64 : le poste le garde avec les autres données, l'équipe peut donc l'écouter pendant une coupure. */
    public Son audio(Long id) {
        ConsigneSoin consigne = lire(id);
        ConsigneSoinAudio son = sons.findById(consigne.getId())
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Cette consigne n’a pas de message vocal."));
        return new Son(son.getTypeContenu(), Base64.getEncoder().encodeToString(son.getContenu()));
    }

    public Son audioMessage(Long id) {
        ConsigneSoinMessage message = messages.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Réponse introuvable."));
        lire(message.getConsigne().getId());
        ConsigneSoinMessageAudio son = sonsMessages.findById(id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Cette réponse n’a pas de message vocal."));
        return new Son(son.getTypeContenu(), Base64.getEncoder().encodeToString(son.getContenu()));
    }

    // ---------------------------------------------------------------- Le médecin

    @Transactional
    public VueConsigne creer(NouvelleConsigne demande, Utilisateur auteur) {
        if (demande == null) throw erreur(HttpStatus.BAD_REQUEST, "Enregistrez un message ou écrivez la consigne.");
        String texte = texte(demande.texte(), 1000);
        if ((demande.audio() == null || demande.audio().isBlank()) && texte == null) throw erreur(HttpStatus.BAD_REQUEST, "Enregistrez un message ou écrivez la consigne.");
        Patient patient;
        Sejour sejour = null;
        if (demande.sejourId() != null) {
            sejour = sejours.findById(demande.sejourId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Séjour introuvable."));
            if (!sejour.enCours()) throw erreur(HttpStatus.CONFLICT, "Ce séjour est clôturé : le dossier de soins est en lecture seule.");
            patient = sejour.getPatient();
            if (demande.patientId() != null && !demande.patientId().equals(patient.getId())) {
                throw erreur(HttpStatus.CONFLICT, "Ce séjour concerne un autre patient.");
            }
        } else {
            if (demande.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient.");
            patient = patients.findById(demande.patientId()).filter(Patient::isEnabled)
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
            // Patient hospitalisé : la consigne rejoint sa fiche de soins, même dictée depuis la consultation.
            sejour = sejours.enCoursDuPatient(patient.getId()).stream().findFirst().orElse(null);
        }
        Voix voix = Voix.de(demande.audio(), demande.type(), demande.dureeSecondes());
        if (demande.remplaceId() != null) {
            ConsigneSoin ancienne = lire(demande.remplaceId());
            if (!ancienne.getAuteur().equals(auteur.getId())) throw erreur(HttpStatus.FORBIDDEN, "Seul le médecin qui a laissé la consigne peut la préciser.");
            if (!ancienne.getPatient().getId().equals(patient.getId())) throw erreur(HttpStatus.CONFLICT, "Cette consigne concerne un autre patient.");
            if (ancienne.ouverte()) ancienne.annuler("Remplacée par une nouvelle consigne.");
        }
        ConsigneSoin consigne = consignes.saveAndFlush(new ConsigneSoin(patient, sejour, demande.consultationId(), demande.urgente(), texte, voix == null ? null : voix.duree(),
                auteur.getId(), JournalService.nom(auteur)));
        if (voix != null) sons.saveAndFlush(new ConsigneSoinAudio(consigne.getId(), voix.type(), voix.contenu()));
        return vue(consigne);
    }

    @Transactional
    public VueConsigne annuler(Long id, String motif, Utilisateur auteur) {
        ConsigneSoin consigne = lire(id);
        if (!consigne.getAuteur().equals(auteur.getId())) throw erreur(HttpStatus.FORBIDDEN, "Seul le médecin qui a laissé la consigne peut l’annuler.");
        if (consigne.getEtat() == Etat.FAITE) throw erreur(HttpStatus.CONFLICT, "Ce soin est déjà fait : la consigne ne s’annule plus.");
        String raison = texte(motif, 300);
        if (raison == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le motif de l’annulation.");
        if (consigne.ouverte()) consigne.annuler(raison);
        return vue(consigne);
    }

    // ---------------------------------------------------------------- L'équipe de soins

    /** « J'ai compris » ou « À préciser » (la question, dite ou écrite, est alors obligatoire). */
    @Transactional
    public VueConsigne repondre(Long id, Reponse demande, Utilisateur auteur) {
        ConsigneSoin consigne = ouverte(id);
        if (demande == null || demande.comprise() == null) throw erreur(HttpStatus.BAD_REQUEST, "Dites si la consigne est comprise.");
        boolean dite = ajouter(consigne, false, demande.commentaire(), demande.audio(), demande.type(), demande.dureeSecondes(), auteur);
        if (!demande.comprise() && !dite) throw erreur(HttpStatus.BAD_REQUEST, "Dites ou écrivez ce que le médecin doit préciser.");
        consigne.repondre(demande.comprise(), auteur.getId(), JournalService.nom(auteur));
        return vue(consigne);
    }

    /**
     * Réponse libre. L'équipe informe le médecin sans changer l'étape du soin ; un médecin (l'auteur, ou celui de garde) précise
     * la consigne, et l'équipe doit alors l'écouter de nouveau.
     */
    @Transactional
    public VueConsigne discuter(Long id, Message demande, Utilisateur auteur) {
        ConsigneSoin consigne = lire(id);
        boolean medecin = consigne.getAuteur().equals(auteur.getId()) || peut(auteur, Permission.SOINS_PRESCRIRE);
        if (medecin) consigne = ouverte(id);
        else if (consigne.getEtat() == Etat.ANNULEE) throw erreur(HttpStatus.CONFLICT, "Cette consigne a été annulée ou remplacée par le médecin.");
        if (demande == null || !ajouter(consigne, medecin, demande.texte(), demande.audio(), demande.type(), demande.dureeSecondes(), auteur)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Enregistrez un message ou écrivez votre réponse.");
        }
        if (medecin) {
            deLEquipe(consigne).forEach(ConsigneSoinMessage::lu);
            consigne.preciser();
        }
        return vue(consigne);
    }

    /** Le médecin a écouté ou lu les réponses de l'équipe. */
    @Transactional
    public VueConsigne lue(Long id) {
        ConsigneSoin consigne = lire(id);
        deLEquipe(consigne).forEach(ConsigneSoinMessage::lu);
        return vue(consigne);
    }

    @Transactional
    public VueConsigne faire(Long id, Message compteRendu, Utilisateur auteur) {
        ConsigneSoin consigne = lire(id);
        if (consigne.getEtat() == Etat.FAITE) {
            throw erreur(HttpStatus.CONFLICT, "Ce soin a déjà été noté fait par " + (consigne.getFaiteParNom() == null ? "un collègue" : consigne.getFaiteParNom()) + ".");
        }
        if (consigne.getEtat() == Etat.ANNULEE) throw erreur(HttpStatus.CONFLICT, "Cette consigne a été annulée ou remplacée par le médecin.");
        if (compteRendu != null) {
            ajouter(consigne, false, compteRendu.texte(), compteRendu.audio(), compteRendu.type(), compteRendu.dureeSecondes(), auteur);
        }
        consigne.faire(auteur.getId(), JournalService.nom(auteur));
        return vue(consigne);
    }

    // ---------------------------------------------------------------- Outils

    /** Vrai si quelque chose a été dit ou écrit. */
    private boolean ajouter(ConsigneSoin consigne, boolean duMedecin, String ecrit, String audio, String type, Integer duree, Utilisateur auteur) {
        String texte = texte(ecrit, 500);
        Voix voix = Voix.de(audio, type, duree);
        if (texte == null && voix == null) return false;
        ConsigneSoinMessage message = messages.saveAndFlush(new ConsigneSoinMessage(consigne, duMedecin, texte, voix == null ? null : voix.duree(),
                auteur.getId(), JournalService.nom(auteur)));
        if (voix != null) sonsMessages.saveAndFlush(new ConsigneSoinMessageAudio(message.getId(), voix.type(), voix.contenu()));
        return true;
    }

    private List<ConsigneSoinMessage> deLEquipe(ConsigneSoin consigne) {
        return messages.findByConsigne_IdInOrderByIdAsc(List.of(consigne.getId())).stream().filter(m -> !m.isDuMedecin()).toList();
    }

    private static boolean peut(Utilisateur u, Permission permission) {
        return u.getAuthorities().stream().anyMatch(a -> permission.code().equals(a.getAuthority()));
    }

    /** L'administration ne soigne pas : elle ne voit que les consignes que le compte a laissées lui-même. */
    private List<VueConsigne> visibles(List<ConsigneSoin> liste) {
        boolean soignant = secret.soignant();
        Long moi = secret.lecteur();
        List<ConsigneSoin> lisibles = liste.stream().filter(c -> soignant || c.getAuteur().equals(moi)).toList();
        Map<Long, List<ConsigneSoinMessage>> echanges = lisibles.isEmpty() ? Map.of()
                : messages.findByConsigne_IdInOrderByIdAsc(lisibles.stream().map(ConsigneSoin::getId).toList()).stream()
                        .collect(Collectors.groupingBy(m -> m.getConsigne().getId()));
        return lisibles.stream().map(c -> new VueConsigne(c, moi, echanges.getOrDefault(c.getId(), List.of()))).toList();
    }

    private VueConsigne vue(ConsigneSoin c) {
        return new VueConsigne(c, secret.lecteur(), messages.findByConsigne_IdInOrderByIdAsc(List.of(c.getId())));
    }

    private ConsigneSoin lire(Long id) {
        ConsigneSoin consigne = consignes.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consigne introuvable."));
        if (!secret.soignant() && !consigne.getAuteur().equals(secret.lecteur())) {
            throw erreur(HttpStatus.FORBIDDEN, "Secret médical : l’administration n’écoute pas les consignes de soins.");
        }
        return consigne;
    }

    private ConsigneSoin ouverte(Long id) {
        ConsigneSoin consigne = lire(id);
        if (consigne.getEtat() == Etat.FAITE) throw erreur(HttpStatus.CONFLICT, "Ce soin est déjà noté fait.");
        if (consigne.getEtat() == Etat.ANNULEE) throw erreur(HttpStatus.CONFLICT, "Cette consigne a été annulée ou remplacée par le médecin.");
        return consigne;
    }

    private static byte[] decoder(String base64) {
        if (base64.length() > TAILLE_MAX / 3 * 4 + 8) throw erreur(HttpStatus.CONTENT_TOO_LARGE, "Message trop long : cinq minutes au maximum.");
        try {
            byte[] son = Base64.getDecoder().decode(base64.strip());
            if (son.length < 200) throw erreur(HttpStatus.BAD_REQUEST, "Le message est vide : recommencez l’enregistrement.");
            return son;
        } catch (IllegalArgumentException e) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le message vocal est illisible : recommencez l’enregistrement.");
        }
    }

    /** Le type est vérifié sur les premiers octets : seul un vrai enregistrement est gardé, jamais un autre fichier. */
    private static String typeReconnu(String annonce, byte[] son) {
        String type = annonce == null ? "" : annonce.toLowerCase(Locale.ROOT);
        if (commence(son, 0, 0x1A, 0x45, 0xDF, 0xA3)) return type.startsWith("audio/webm") && type.length() <= 60 ? type : "audio/webm";
        if (commence(son, 0, 'O', 'g', 'g', 'S')) return "audio/ogg";
        if (commence(son, 4, 'f', 't', 'y', 'p')) return "audio/mp4";
        if (commence(son, 0, 'R', 'I', 'F', 'F') && commence(son, 8, 'W', 'A', 'V', 'E')) return "audio/wav";
        throw erreur(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Ce format n’est pas un message vocal reconnu.");
    }

    private static boolean commence(byte[] son, int position, int... attendus) {
        for (int i = 0; i < attendus.length; i++) if ((son[position + i] & 0xFF) != attendus[i]) return false;
        return true;
    }

    private static String texte(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        String propre = valeur.strip();
        if (propre.length() > maximum) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long : " + maximum + " caractères au maximum.");
        return propre;
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }

    /** Enregistrement vérifié, prêt à être rangé ; nul si rien n'a été dit. */
    private record Voix(byte[] contenu, String type, int duree) {
        static Voix de(String audio, String type, Integer duree) {
            if (audio == null || audio.isBlank()) return null;
            byte[] son = decoder(audio);
            return new Voix(son, typeReconnu(type, son), Math.clamp(duree == null ? 1 : duree, 1, DUREE_MAX));
        }
    }

    // ---------------------------------------------------------------- Échanges

    /** audio : enregistrement en base64 ; type : type annoncé par le navigateur. */
    public record NouvelleConsigne(Long patientId, Long sejourId, Integer consultationId, String texte, boolean urgente, String audio,
                                   String type, Integer dureeSecondes, Long remplaceId) {}
    public record Reponse(Boolean comprise, String commentaire, String audio, String type, Integer dureeSecondes) {}
    public record Message(String texte, String audio, String type, Integer dureeSecondes) {}
    public record Son(String type, String contenu) {}

    public record VueConsigne(Long id, Long patientId, String patient, Long sejourId, String lieu, Integer consultationId, Etat etat,
                              boolean urgente, String texte, boolean vocale, Integer dureeSecondes, Instant creeLe, boolean mienne, String auteur,
                              Instant ecouteeLe, String ecouteePar, Instant faiteLe, String faitePar,
                              Instant annuleeLe, String motifAnnulation, List<VueMessage> messages) {
        VueConsigne(ConsigneSoin c, Long lecteur, List<ConsigneSoinMessage> messages) {
            this(c.getId(), c.getPatient().getId(), JournalService.nom(c.getPatient()), c.getSejour() == null ? null : c.getSejour().getId(),
                    lieu(c.getSejour()), c.getConsultationId(), c.getEtat(), c.isUrgente(), c.getTexte(), c.getDureeSecondes() != null,
                    c.getDureeSecondes(), c.getCreeLe(), c.getAuteur().equals(lecteur), c.getAuteurNom(), c.getEcouteeLe(), c.getEcouteeParNom(),
                    c.getFaiteLe(), c.getFaiteParNom(), c.getAnnuleeLe(), c.getMotifAnnulation(),
                    messages.stream().map(m -> new VueMessage(m, lecteur)).toList());
        }

        private static String lieu(Sejour s) {
            return s == null ? null : s.getLit().getChambre().getUnite().getNom() + " · chambre " + s.getLit().getChambre().getNumero()
                    + ", lit " + s.getLit().getNumero();
        }
    }

    /** lu : le médecin en a pris connaissance (réponses de l'équipe). */
    public record VueMessage(Long id, boolean duMedecin, boolean mien, String auteur, String texte, boolean vocale, Integer dureeSecondes,
                             Instant creeLe, boolean lu) {
        VueMessage(ConsigneSoinMessage m, Long lecteur) {
            this(m.getId(), m.isDuMedecin(), m.getAuteur().equals(lecteur), m.getAuteurNom(), m.getTexte(), m.getDureeSecondes() != null,
                    m.getDureeSecondes(), m.getCreeLe(), m.getLuLe() != null);
        }
    }
}
