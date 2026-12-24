package Gestion.Clinique.Samake.HorsLigne;

import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.Consultation;
import Gestion.Clinique.Samake.Model.EtatTicket;
import Gestion.Clinique.Samake.Model.MotifConsultation;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Ticket;
import Gestion.Clinique.Samake.Model.Utilisateur;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Pendant une coupure, chaque poste travaille seul : la caisse ou le médecin ne voit pas le ticket fait à l'accueil et note le même
 * patient de son côté. Au retour du réseau, les morceaux d'une même visite se rejoignent ici, quel que soit le poste qui revient le
 * premier. Ne concerne que les saisies rejouées. Au moindre doute rien n'est rapproché : deux fiches en double se fusionnent,
 * deux malades mélangés dans la même fiche ne se séparent plus.
 */
@Service
@RequiredArgsConstructor
public class VisiteSeparee {
    private static final Duration JOURNEE = Duration.ofHours(12), URGENCE = Duration.ofHours(2), HORLOGES = Duration.ofMinutes(15);
    private final EntityManager em;
    private final JournalService journal;

    /** Nouveau patient inscrit sur deux postes : mêmes prénom et nom, même téléphone, fiche créée depuis la coupure. */
    public Optional<Patient> dejaInscrit(String prenom, String nom, String telephone) {
        String qui = mots(prenom + " " + nom), numero = finDuNumero(telephone);
        if (!SaisieHorsLigne.rejouee() || prenom.isBlank() || nom.startsWith("À COMPLÉTER") || numero.length() < 8) return Optional.empty();
        List<Long> memes = em.createQuery("""
                select p.id, p.prenom, p.nom, p.phone from Patient p where p.id in (
                    select j.objetId from JournalActivite j where j.objet = 'PATIENT' and j.action = 'CREATION' and j.quand >= :depuis)""", Object[].class)
            .setParameter("depuis", SaisieHorsLigne.maintenant().minus(JOURNEE)).getResultStream()
            .filter(p -> numero.equals(finDuNumero((String) p[3])) && qui.equals(mots(p[1] + " " + p[2])))
            .map(p -> (Long) p[0]).toList();
        return memes.size() == 1 ? Optional.ofNullable(em.find(Patient.class, memes.get(0))).filter(Patient::isEnabled) : Optional.empty();
    }

    /** Le même patient, pour le même motif, déjà noté par un collègue et pas encore vu à l'heure de ce ticket : c'est la même visite. */
    public Optional<Ticket> dejaNotee(Patient patient, MotifConsultation motif, Utilisateur auteur) {
        if (!SaisieHorsLigne.rejouee() || patient == null || motif == null) return Optional.empty();
        verrouiller(patient.getId());
        Instant moment = SaisieHorsLigne.maintenant();
        List<Ticket> memes = em.createQuery("""
                select t from Ticket t where t.patient.id = :patient and t.motifConsultation.id = :motif and t.user.id <> :auteur
                    and t.dateCreation between :debut and :fin and (t.etat is null or t.etat <> 'Traiter')
                    and not exists (select c.id from Consultation c where c.ticket = t and c.dateCreation < :dejaVu)""", Ticket.class)
            .setParameter("patient", patient.getId()).setParameter("motif", motif.getId()).setParameter("auteur", auteur.getId())
            .setParameter("debut", Date.from(moment.minus(JOURNEE))).setParameter("fin", Date.from(moment.plus(JOURNEE)))
            .setParameter("dejaVu", Date.from(moment.minus(HORLOGES))).getResultList();
        if (memes.size() != 1) return Optional.empty();
        journal.tracer(JournalService.TICKET, memes.get(0).getId(), "COUPURE",
            "Aussi noté sur un autre poste pendant la coupure, par " + JournalService.nom(auteur) + " : une seule visite gardée");
        return Optional.of(memes.get(0));
    }

    /** Consultation faite sur un autre poste et arrivée avant ce ticket : elle s'y rattache, et le patient quitte la file d'attente. */
    public void rattacher(Ticket ticket) {
        if (!SaisieHorsLigne.rejouee() || ticket.getPatient() == null) return;
        Instant moment = ticket.getDateCreation().toInstant();
        List<Consultation> faites = em.createQuery("""
                select c from Consultation c where c.patient.id = :patient and c.ticket is null and c.dateCreation between :debut and :fin""", Consultation.class)
            .setParameter("patient", ticket.getPatient().getId())
            .setParameter("debut", Date.from(moment.minus(URGENCE))).setParameter("fin", Date.from(moment.plus(JOURNEE))).getResultList();
        if (faites.size() != 1) return;
        Consultation faite = faites.get(0);
        faite.setTicket(ticket);
        ticket.setMedecin(faite.getMedecin());
        ticket.setPrisEnChargeLe(faite.getDateCreation());
        ticket.setEtat(EtatTicket.EN_CONSULTATION);
        journal.tracer(JournalService.TICKET, ticket.getId(), "CONSULTATION",
            "Consultation nº " + faite.getNumero() + " faite sur un autre poste pendant la coupure");
    }

    /**
     * Deux postes qui reviennent au même instant pour le même patient passent l'un après l'autre. « find » et non une requête :
     * une requête ne verrouille pas une fiche déjà lue dans la même transaction.
     */
    public void verrouiller(Long patientId) {
        if (SaisieHorsLigne.rejouee()) em.find(Patient.class, patientId, LockModeType.PESSIMISTIC_WRITE);
    }

    /** Un ticket pris à l'accueil peut l'être un peu après la consultation (urgence), jamais le lendemain. */
    public static Date finDeVisite() { return Date.from(SaisieHorsLigne.maintenant().plus(URGENCE)); }

    /** « DIARRA Awa », « Awa Diarra » et « awa diarrà » désignent la même personne. */
    private static String mots(String nom) {
        String simple = Normalizer.normalize(nom, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return Arrays.stream(simple.split("[^a-z0-9]+")).filter(m -> !m.isEmpty()).sorted().collect(Collectors.joining(" "));
    }

    /** Les huit derniers chiffres : « +223 76 12 34 56 » et « 76123456 » sont le même numéro. */
    private static String finDuNumero(String telephone) {
        String chiffres = telephone == null ? "" : telephone.replaceAll("\\D", "");
        return chiffres.length() > 8 ? chiffres.substring(chiffres.length() - 8) : chiffres;
    }
}
