package Gestion.Clinique.Samake.Agenda;

import Gestion.Clinique.Samake.DTO.TicketRequest;
import Gestion.Clinique.Samake.Journal.JournalService;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Personnel.MedecinsService;
import Gestion.Clinique.Samake.Repository.*;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import Gestion.Clinique.Samake.Service.TicketService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

/**
 * Agenda des médecins, tenu par l'accueil et par les médecins eux-mêmes : plages de consultation, rendez-vous des patients,
 * rappels et arrivées. Une heure ne se donne jamais deux fois : le médecin est verrouillé le temps de l'enregistrement.
 */
@Service
@Transactional(readOnly = true)
public class AgendaService {
    static final ZoneId ZONE = MedecinsService.ZONE;
    static final int DUREE_PAR_DEFAUT = 30;
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RendezVousRepository rendezVous;
    private final EmploiDuTempsRepository plages;
    private final UtilisateurRepository utilisateurs;
    private final PatientRepository patients;
    private final MotifConsultationRepository motifs;
    private final MedecinsService medecins;
    private final TicketService tickets;
    private final CourrierRendezVous courrier;
    private final JournalService journal;

    public AgendaService(RendezVousRepository rendezVous, EmploiDuTempsRepository plages, UtilisateurRepository utilisateurs,
                         PatientRepository patients, MotifConsultationRepository motifs, MedecinsService medecins, TicketService tickets,
                         CourrierRendezVous courrier, JournalService journal) {
        this.rendezVous = rendezVous;
        this.plages = plages;
        this.utilisateurs = utilisateurs;
        this.patients = patients;
        this.motifs = motifs;
        this.medecins = medecins;
        this.tickets = tickets;
        this.courrier = courrier;
        this.journal = journal;
    }

    // ---------------------------------------------------------------- Vues

    public record Plage(Long id, Long medecinId, String medecin, LocalDate jour, LocalTime debut, LocalTime fin, int rendezVous) {}
    public record Rdv(int id, LocalDate jour, LocalTime debut, LocalTime fin, String statut, String motif, Long medecinId, String medecin,
                      Long patientId, String patient, String numeroDossier, String telephone, boolean horsPlanning, String motifAnnulation,
                      Long ticketId, Instant rappeleLe, String rappelePar, boolean demandeDuPatient) {}
    public record Semaine(LocalDate du, LocalDate au, List<Plage> plages, List<Rdv> rendezVous, long aConfirmer) {}
    /** @param etat LIBRE, PRIS ou PASSE */
    public record Heure(LocalTime heure, String etat) {}
    public record Journee(LocalDate jour, boolean plagePubliee, List<Heure> heures) {}
    public record PlagesCreees(int creees, int ignorees, String message) {}

    // ---------------------------------------------------------------- Demandes

    public record Demande(Long medecinId, Long patientId, LocalDate jour, LocalTime debut, Integer duree, String motif, Boolean horsPlanning) {}
    public record Motif(String motif) {}
    public record Arrivee(Integer motifConsultationId) {}
    /** Une plage unique (jour) ou répétée : chaque semaine, les jours choisis, de {@code jour} à {@code jusquau}. */
    public record DemandePlages(Long medecinId, LocalDate jour, LocalDate jusquau, Set<DayOfWeek> jours, LocalTime debut, LocalTime fin) {}

    // ---------------------------------------------------------------- Lecture

    public Semaine semaine(LocalDate du, LocalDate au, Long medecinId) {
        LocalDate debut = du == null ? aujourdhui() : du, fin = au == null ? debut : au;
        if (fin.isBefore(debut) || fin.isAfter(debut.plusDays(62))) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez une période de deux mois au plus.");
        List<Rdv> rdv = vues(rendezVous.periode(debut, fin, medecinId));
        List<Plage> publiees = plages.periode(debut, fin, medecinId).stream().map(p -> new Plage(p.getId(), p.getCreateur().getId(),
                MedecinsService.nom(p.getCreateur()), p.getJour(), p.getHeureDebut(), p.getHeureFin(),
                (int) rdv.stream().filter(r -> dansPlage(r, p)).count())).toList();
        return new Semaine(debut, fin, publiees, rdv, rendezVous.aConfirmer(aujourdhui(), medecinId).size());
    }

    private static boolean dansPlage(Rdv r, EmploiDuTemps p) {
        return !StatutRendezVous.ANNULE.equals(r.statut()) && r.debut() != null && p.getCreateur().getId().equals(r.medecinId()) && p.getJour().equals(r.jour())
                && !r.debut().isBefore(p.getHeureDebut()) && r.debut().isBefore(p.getHeureFin());
    }

    public List<Rdv> aConfirmer(Long medecinId) { return vues(rendezVous.aConfirmer(aujourdhui(), medecinId)); }

    public List<Rdv> duPatient(Long patientId) { return vues(rendezVous.duPatient(patientId)); }

    /** Heures proposées dans les plages publiées du médecin ce jour-là, avec leur état. */
    public Journee heures(Long medecinId, LocalDate jour, Integer duree, Integer ignorer) {
        if (medecinId == null || jour == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le médecin et le jour.");
        return heures(plages.periode(jour, jour, medecinId), medecinId, jour, duree(duree), ignorer == null ? 0 : ignorer);
    }

    Journee heures(List<EmploiDuTemps> publiees, Long medecinId, LocalDate jour, int minutes, int ignorer) {
        List<RendezVous> pris = rendezVous.conflitsMedecin(medecinId, jour, LocalTime.MIN, LocalTime.of(23, 59, 59), ignorer, StatutRendezVous.LIBERENT);
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        Map<LocalTime, Heure> heures = new TreeMap<>();
        for (EmploiDuTemps p : publiees) {
            int fin = p.getHeureFin().toSecondOfDay() / 60;
            for (int m = p.getHeureDebut().toSecondOfDay() / 60; m + minutes <= fin; m += minutes) {
                LocalTime d = LocalTime.ofSecondOfDay(m * 60L), f = d.plusMinutes(minutes);
                boolean occupe = pris.stream().anyMatch(r -> r.getHeureDebut().isBefore(f) && r.getHeureFin().isAfter(d));
                heures.put(d, new Heure(d, jour.atTime(d).isBefore(maintenant) ? "PASSE" : occupe ? "PRIS" : "LIBRE"));
            }
        }
        return new Journee(jour, !publiees.isEmpty(), List.copyOf(heures.values()));
    }

    // ---------------------------------------------------------------- Rendez-vous

    @Transactional
    public Rdv prendre(Demande d, Utilisateur auteur) {
        if (d == null || d.medecinId() == null || d.patientId() == null || d.jour() == null || d.debut() == null)
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient, le médecin, le jour et l’heure.");
        utilisateurs.verrouiller(d.medecinId());
        Utilisateur medecin = medecins.choisi(d.medecinId(), true);
        Patient patient = patients.findById(d.patientId()).filter(Patient::isEnabled)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        RendezVous r = new RendezVous();
        r.setPatient(patient);
        r.setCreeParId(auteur.getId());
        r.setCreeLe(Instant.now());
        placer(r, medecin, d.jour(), d.debut(), duree(d.duree()), Boolean.TRUE.equals(d.horsPlanning()));
        r.setDescription(texte(d.motif(), 255));
        r.setStatut(StatutRendezVous.CONFIRME);
        rendezVous.saveAndFlush(r);
        tracer(r, "Rendez-vous pris : " + resume(r));
        courrier.confirmer(r);
        return vue(r);
    }

    /** Déplace ou corrige un rendez-vous à venir (jour, heure, médecin, motif). */
    @Transactional
    public Rdv deplacer(int id, Demande d) {
        RendezVous r = trouver(id);
        if (!StatutRendezVous.attendu(r.getStatut()))
            throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous est déjà " + minuscule(r.getStatut()) + " : prenez-en un nouveau.");
        if (d == null || d.medecinId() == null || d.jour() == null || d.debut() == null)
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le médecin, le jour et l’heure.");
        String avant = resume(r);
        boolean memeHeure = r.getMedecin() != null && r.getMedecin().getId().equals(d.medecinId()) && r.getJour().equals(d.jour())
                && r.getHeureDebut().equals(d.debut()) && Duration.between(r.getHeureDebut(), r.getHeureFin()).toMinutes() == duree(d.duree());
        if (!memeHeure) {
            utilisateurs.verrouiller(d.medecinId());
            placer(r, medecins.choisi(d.medecinId(), true), d.jour(), d.debut(), duree(d.duree()), Boolean.TRUE.equals(d.horsPlanning()));
            r.setRappeleLe(null);
            r.setRappelePar(null);
        }
        r.setDescription(texte(d.motif(), 255));
        r.setStatut(StatutRendezVous.CONFIRME);
        rendezVous.saveAndFlush(r);
        if (!memeHeure) {
            tracer(r, "Rendez-vous déplacé : " + avant + " → " + resume(r));
            courrier.confirmer(r);
        }
        return vue(r);
    }

    @Transactional
    public Rdv confirmer(int id) {
        RendezVous r = trouver(id);
        String statut = StatutRendezVous.lire(r.getStatut());
        if (StatutRendezVous.CONFIRME.equals(statut)) return vue(r);
        if (!StatutRendezVous.EN_ATTENTE.equals(statut)) throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous est déjà " + minuscule(statut) + ".");
        r.setStatut(StatutRendezVous.CONFIRME);
        tracer(r, "Rendez-vous confirmé : " + resume(r));
        courrier.confirmer(r);
        return vue(r);
    }

    @Transactional
    public Rdv annuler(int id, String motif) {
        RendezVous r = trouver(id);
        String statut = StatutRendezVous.lire(r.getStatut());
        if (StatutRendezVous.ANNULE.equals(statut)) return vue(r);
        if (StatutRendezVous.VENU.equals(statut)) throw erreur(HttpStatus.CONFLICT, "Le patient est déjà venu à ce rendez-vous.");
        String raison = texte(motif, 300);
        if (raison == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi le rendez-vous est annulé.");
        r.setStatut(StatutRendezVous.ANNULE);
        r.setMotifAnnulation(raison);
        tracer(r, "Rendez-vous annulé : " + resume(r) + " (" + raison + ")");
        courrier.annuler(r);
        return vue(r);
    }

    @Transactional
    public Rdv absent(int id) {
        RendezVous r = trouver(id);
        if (!StatutRendezVous.attendu(r.getStatut())) throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous n’est plus attendu.");
        if (r.getJour().atTime(r.getHeureDebut()).isAfter(LocalDateTime.now(ZONE)))
            throw erreur(HttpStatus.CONFLICT, "L’heure du rendez-vous n’est pas encore passée.");
        r.setStatut(StatutRendezVous.ABSENT);
        tracer(r, "Patient absent au rendez-vous : " + resume(r));
        return vue(r);
    }

    /** Le patient a été prévenu (appel ou message envoyé depuis le téléphone de l'accueil). */
    @Transactional
    public Rdv rappele(int id, Utilisateur auteur) {
        RendezVous r = trouver(id);
        if (!StatutRendezVous.attendu(r.getStatut())) throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous n’est plus attendu.");
        r.setRappeleLe(Instant.now());
        r.setRappelePar(JournalService.nom(auteur));
        return vue(r);
    }

    /** Le patient est là : son ticket est créé avec le médecin du rendez-vous, et il passe à la caisse comme les autres. */
    @Transactional
    public Rdv arrive(int id, Arrivee demande, Utilisateur auteur) throws Exception {
        if (!auteur.permissionsEffectives().contains(Permission.ACCUEIL_CREATE.code()))
            throw erreur(HttpStatus.FORBIDDEN, "La création du ticket revient à l’accueil.");
        RendezVous r = rendezVous.findForUpdateById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Rendez-vous introuvable."));
        String statut = StatutRendezVous.lire(r.getStatut());
        if (StatutRendezVous.VENU.equals(statut)) return vue(r);
        if (StatutRendezVous.ANNULE.equals(statut)) throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous est annulé : créez un ticket ou un nouveau rendez-vous.");
        if (!r.getJour().equals(aujourdhui()))
            throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous est prévu le " + JOUR.format(r.getJour()) + ". Déplacez-le à aujourd’hui si le patient est là.");
        MotifConsultation motif = demande == null || demande.motifConsultationId() == null ? null
                : motifs.findById(demande.motifConsultationId()).orElse(null);
        if (motif == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le motif de consultation : il fixe le prix de la visite.");
        Patient patient = patients.findById(r.getPatient().getId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        Long medecin = MedecinsService.consulte(r.getMedecin()) ? r.getMedecin().getId() : null;
        String description = "Rendez-vous de " + HEURE.format(r.getHeureDebut()) + (medecin == null ? " avec " + MedecinsService.nom(r.getMedecin()) : "")
                + (r.getDescription() == null ? "" : " : " + r.getDescription());
        Ticket ticket = tickets.ajouterTicket(new TicketRequest(description.length() > 255 ? description.substring(0, 255) : description,
                patient.getPhone(), motif, patient.getId(), null, medecin));
        r.setTicketId(ticket.getId());
        r.setStatut(StatutRendezVous.VENU);
        rendezVous.flush();
        return vue(r);
    }

    // ---------------------------------------------------------------- Demandes faites par le patient (application mobile)

    @Transactional
    public RendezVous demander(Patient patient, Long plageId, LocalTime debut, LocalTime fin, String motif) {
        EmploiDuTemps plage = plageId == null ? null : plages.findById(plageId).orElse(null);
        if (plage == null) throw erreur(HttpStatus.NOT_FOUND, "Ce créneau n’existe plus.");
        if (rendezVous.countByPatient_IdAndStatutAndJourGreaterThanEqual(patient.getId(), StatutRendezVous.EN_ATTENTE, aujourdhui()) >= 5)
            throw erreur(HttpStatus.CONFLICT, "Vous avez déjà cinq demandes en attente.");
        utilisateurs.verrouiller(plage.getCreateur().getId());
        RendezVous r = new RendezVous();
        r.setPatient(patient);
        r.setCreeParId(patient.getId());
        r.setCreeLe(Instant.now());
        dansLaPlage(r, plage, debut, fin);
        r.setDescription(texte(motif, 255));
        r.setStatut(StatutRendezVous.EN_ATTENTE);
        rendezVous.saveAndFlush(r);
        tracer(r, "Rendez-vous demandé par le patient : " + resume(r));
        return r;
    }

    /** Le patient change l'heure : la demande repasse en attente de confirmation. */
    @Transactional
    public RendezVous modifierParPatient(Patient patient, int id, LocalTime debut, LocalTime fin, String motif) {
        RendezVous r = duPatient(patient, id);
        if (!StatutRendezVous.attendu(r.getStatut()) || r.getEmploiDuTemps() == null)
            throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous ne peut plus être modifié. Appelez l’établissement.");
        if (!r.getHeureDebut().equals(debut) || !r.getHeureFin().equals(fin)) {
            utilisateurs.verrouiller(r.getMedecin().getId());
            dansLaPlage(r, r.getEmploiDuTemps(), debut, fin);
            r.setStatut(StatutRendezVous.EN_ATTENTE);
            tracer(r, "Heure changée par le patient : " + resume(r));
        }
        r.setDescription(texte(motif, 255));
        return rendezVous.saveAndFlush(r);
    }

    /** Demande pas encore confirmée : retirée. Rendez-vous confirmé : annulé, pour que l'accueil le voie. */
    @Transactional
    public void retirerParPatient(Patient patient, int id) {
        RendezVous r = duPatient(patient, id);
        String statut = StatutRendezVous.lire(r.getStatut());
        if (StatutRendezVous.VENU.equals(statut) || StatutRendezVous.ABSENT.equals(statut))
            throw erreur(HttpStatus.CONFLICT, "Ce rendez-vous est passé : il reste dans votre historique.");
        if (StatutRendezVous.CONFIRME.equals(statut)) {
            r.setStatut(StatutRendezVous.ANNULE);
            r.setMotifAnnulation("Annulé par le patient");
            tracer(r, "Rendez-vous annulé par le patient : " + resume(r));
        } else rendezVous.delete(r);
    }

    public List<RendezVous> mesRendezVous(Patient patient) { return rendezVous.duPatient(patient.getId()); }

    public RendezVous duPatient(Patient patient, int id) {
        return rendezVous.findByIdAndPatient_Id(id, patient.getId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Rendez-vous introuvable."));
    }

    /** Plages à venir des médecins en activité. */
    public List<EmploiDuTemps> plagesOuvertes(LocalDate jour, String specialite) {
        LocalDate debut = jour == null ? aujourdhui() : jour, fin = jour == null ? debut.plusDays(60) : jour;
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        return plages.periode(debut, fin, null).stream()
                .filter(p -> p.getCreateur().isEnabled() && p.getJour().atTime(p.getHeureFin()).isAfter(maintenant))
                .filter(p -> specialite == null || specialite.isBlank() || specialite.strip().equalsIgnoreCase(p.getCreateur().getSpecialite())).toList();
    }

    public boolean complete(EmploiDuTemps p) {
        return heures(List.of(p), p.getCreateur().getId(), p.getJour(), 15, 0).heures().stream().noneMatch(h -> "LIBRE".equals(h.etat()));
    }

    // ---------------------------------------------------------------- Plages de consultation

    @Transactional
    public PlagesCreees creerPlages(DemandePlages d, Utilisateur auteur) {
        if (d == null || d.jour() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le jour.");
        Utilisateur medecin = medecinDesPlages(d.medecinId(), auteur);
        verifierHeures(d.debut(), d.fin());
        LocalDate fin = d.jusquau() == null ? d.jour() : d.jusquau();
        if (d.jour().isBefore(aujourdhui())) throw erreur(HttpStatus.BAD_REQUEST, "Ce jour est déjà passé.");
        if (fin.isBefore(d.jour())) throw erreur(HttpStatus.BAD_REQUEST, "La date de fin précède le premier jour.");
        if (fin.isAfter(d.jour().plusMonths(6))) throw erreur(HttpStatus.BAD_REQUEST, "Publiez six mois au plus à la fois.");
        Set<DayOfWeek> jours = d.jusquau() == null || d.jours() == null || d.jours().isEmpty() ? EnumSet.of(d.jour().getDayOfWeek()) : d.jours();
        // Des heures déjà finies seraient enregistrées sans jamais apparaître dans l'agenda.
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        if (fin.equals(d.jour()) && !d.jour().atTime(d.fin()).isAfter(maintenant))
            throw erreur(HttpStatus.BAD_REQUEST, "Ces heures sont déjà passées aujourd’hui. Choisissez une heure plus tard ou un autre jour.");
        utilisateurs.verrouiller(medecin.getId());
        List<EmploiDuTemps> existantes = new ArrayList<>(plages.periode(d.jour(), fin, medecin.getId()));
        int creees = 0, ignorees = 0;
        for (LocalDate j = d.jour(); !j.isAfter(fin); j = j.plusDays(1)) {
            if (!jours.contains(j.getDayOfWeek()) || !j.atTime(d.fin()).isAfter(maintenant)) continue;
            if (chevauche(existantes, j, d.debut(), d.fin(), null)) { ignorees++; continue; }
            EmploiDuTemps p = new EmploiDuTemps();
            p.setCreateur(medecin);
            p.setJour(j);
            p.setHeureDebut(d.debut());
            p.setHeureFin(d.fin());
            p.setStatus("Disponible");
            existantes.add(plages.save(p));
            creees++;
        }
        if (creees == 0) throw erreur(HttpStatus.CONFLICT, ignorees == 0 ? "Aucun des jours choisis ne tombe dans cette période."
                : MedecinsService.nom(medecin) + " a déjà des heures de consultation à ce moment-là"
                + (fin.equals(d.jour()) ? " : " + existantes.stream().filter(p -> chevauche(List.of(p), d.jour(), d.debut(), d.fin(), null))
                        .map(p -> "de " + p.getHeureDebut() + " à " + p.getHeureFin()).collect(java.util.stream.Collectors.joining(", ")) : "") + ".");
        return new PlagesCreees(creees, ignorees, (creees == 1 ? "1 plage publiée" : creees + " plages publiées")
                + (ignorees == 0 ? "." : ", " + ignorees + " jour(s) déjà occupé(s) laissé(s) tel(s) quel(s)."));
    }

    @Transactional
    public void modifierPlage(Long id, DemandePlages d, Utilisateur auteur) {
        EmploiDuTemps p = plage(id, auteur);
        if (d == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez les heures.");
        verifierHeures(d.debut(), d.fin());
        utilisateurs.verrouiller(p.getCreateur().getId());
        if (chevauche(plages.periode(p.getJour(), p.getJour(), p.getCreateur().getId()), p.getJour(), d.debut(), d.fin(), id))
            throw erreur(HttpStatus.CONFLICT, "Une autre plage de ce médecin couvre déjà ces heures.");
        boolean dehors = rendezVous.findByEmploiDuTemps_Id(id).stream().anyMatch(r -> StatutRendezVous.attendu(r.getStatut())
                && (r.getHeureDebut().isBefore(d.debut()) || r.getHeureFin().isAfter(d.fin())));
        if (dehors) throw erreur(HttpStatus.CONFLICT, "Des patients ont rendez-vous en dehors de ces nouvelles heures : déplacez-les d’abord.");
        p.setHeureDebut(d.debut());
        p.setHeureFin(d.fin());
    }

    @Transactional
    public void supprimerPlage(Long id, Utilisateur auteur) {
        EmploiDuTemps p = plage(id, auteur);
        List<RendezVous> lies = rendezVous.findByEmploiDuTemps_Id(id);
        if (lies.stream().anyMatch(r -> StatutRendezVous.attendu(r.getStatut())))
            throw erreur(HttpStatus.CONFLICT, "Des patients ont rendez-vous sur cette plage : déplacez ou annulez leurs rendez-vous d’abord.");
        // Les rendez-vous passés ou annulés restent dans l'historique du patient, sans la plage.
        lies.forEach(r -> { r.setMedecin(r.getMedecin()); r.setEmploiDuTemps(null); });
        plages.delete(p);
    }

    /** Un médecin tient son propre planning ; l'accueil et la direction tiennent celui de tous. */
    private Utilisateur medecinDesPlages(Long demande, Utilisateur auteur) {
        Long id = demande == null ? auteur.getId() : demande;
        if (!id.equals(auteur.getId()) && !tientTousLesPlannings(auteur))
            throw erreur(HttpStatus.FORBIDDEN, "Vous publiez seulement vos propres heures de consultation.");
        return medecins.choisi(id, true);
    }

    private EmploiDuTemps plage(Long id, Utilisateur auteur) {
        EmploiDuTemps p = plages.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Plage introuvable."));
        if (!p.getCreateur().getId().equals(auteur.getId()) && !tientTousLesPlannings(auteur))
            throw erreur(HttpStatus.FORBIDDEN, "Cette plage est celle d’un autre médecin.");
        return p;
    }

    private static boolean tientTousLesPlannings(Utilisateur u) {
        return !Set.of("MEDECIN", "SAGE_FEMME").contains(MedecinsService.role(u));
    }

    // ---------------------------------------------------------------- Règles

    private void placer(RendezVous r, Utilisateur medecin, LocalDate jour, LocalTime debut, int minutes, boolean horsPlanning) {
        LocalTime d = debut.withSecond(0).withNano(0), f = d.plusMinutes(minutes);
        if (!f.isAfter(d)) throw erreur(HttpStatus.BAD_REQUEST, "Le rendez-vous doit finir avant minuit.");
        if (jour.isAfter(aujourdhui().plusYears(1))) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez une date dans l’année qui vient.");
        // Quinze minutes de tolérance : l'accueil peut noter un patient qui vient d'arriver.
        if (jour.atTime(d).isBefore(LocalDateTime.now(ZONE).minusMinutes(15))) throw erreur(HttpStatus.BAD_REQUEST, "Cette heure est déjà passée.");
        EmploiDuTemps plage = plages.periode(jour, jour, medecin.getId()).stream()
                .filter(p -> !d.isBefore(p.getHeureDebut()) && !f.isAfter(p.getHeureFin())).findFirst().orElse(null);
        if (plage == null && !horsPlanning)
            throw erreur(HttpStatus.UNPROCESSABLE_CONTENT, MedecinsService.nom(medecin) + " n’a pas publié d’heures de consultation à ce moment-là.");
        verifierLibre(r, medecin.getId(), jour, d, f);
        occuper(r, medecin, plage, jour, d, f);
    }

    private void dansLaPlage(RendezVous r, EmploiDuTemps plage, LocalTime debut, LocalTime fin) {
        verifierHeures(debut, fin);
        if (debut.isBefore(plage.getHeureDebut()) || fin.isAfter(plage.getHeureFin()))
            throw erreur(HttpStatus.CONFLICT, "Choisissez une heure entre " + HEURE.format(plage.getHeureDebut()) + " et " + HEURE.format(plage.getHeureFin()) + ".");
        if (Duration.between(debut, fin).toMinutes() > 120) throw erreur(HttpStatus.CONFLICT, "Un rendez-vous dure deux heures au plus.");
        if (!plage.getJour().atTime(debut).isAfter(LocalDateTime.now(ZONE))) throw erreur(HttpStatus.CONFLICT, "Cette heure est déjà passée.");
        if (!plage.getCreateur().isEnabled()) throw erreur(HttpStatus.CONFLICT, "Ce médecin n’est plus disponible.");
        verifierLibre(r, plage.getCreateur().getId(), plage.getJour(), debut, fin);
        occuper(r, plage.getCreateur(), plage, plage.getJour(), debut, fin);
    }

    private static void occuper(RendezVous r, Utilisateur medecin, EmploiDuTemps plage, LocalDate jour, LocalTime debut, LocalTime fin) {
        r.setMedecin(medecin);
        r.setEmploiDuTemps(plage);
        r.setJour(jour);
        r.setHeureDebut(debut);
        r.setHeureFin(fin);
    }

    private void verifierLibre(RendezVous r, Long medecinId, LocalDate jour, LocalTime debut, LocalTime fin) {
        var pris = rendezVous.conflitsMedecin(medecinId, jour, debut, fin, r.getId(), StatutRendezVous.LIBERENT);
        if (!pris.isEmpty()) throw erreur(HttpStatus.CONFLICT, "Cette heure est déjà prise (" + HEURE.format(pris.getFirst().getHeureDebut())
                + " à " + HEURE.format(pris.getFirst().getHeureFin()) + "). Choisissez une heure libre.");
        var siens = rendezVous.conflitsPatient(r.getPatient().getId(), jour, debut, fin, r.getId());
        if (!siens.isEmpty()) throw erreur(HttpStatus.CONFLICT, "Ce patient a déjà rendez-vous à " + HEURE.format(siens.getFirst().getHeureDebut())
                + " avec " + MedecinsService.nom(siens.getFirst().getMedecin()) + ".");
    }

    private static boolean chevauche(List<EmploiDuTemps> liste, LocalDate jour, LocalTime debut, LocalTime fin, Long sauf) {
        return liste.stream().anyMatch(p -> (sauf == null || !sauf.equals(p.getId())) && p.getJour().equals(jour)
                && p.getHeureDebut().isBefore(fin) && p.getHeureFin().isAfter(debut));
    }

    private static void verifierHeures(LocalTime debut, LocalTime fin) {
        if (debut == null || fin == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez l’heure de début et l’heure de fin.");
        if (!debut.isBefore(fin)) throw erreur(HttpStatus.BAD_REQUEST, "L’heure de fin doit suivre l’heure de début.");
    }

    private static int duree(Integer minutes) {
        int d = minutes == null ? DUREE_PAR_DEFAUT : minutes;
        if (d < 5 || d > 240) throw erreur(HttpStatus.BAD_REQUEST, "Un rendez-vous dure de 5 minutes à 4 heures.");
        return d;
    }

    private RendezVous trouver(int id) {
        return rendezVous.findForUpdateById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Rendez-vous introuvable."));
    }

    private void tracer(RendezVous r, String detail) {
        journal.tracer(JournalService.PATIENT, r.getPatient().getId(), "RENDEZ_VOUS", detail);
    }

    static String resume(RendezVous r) {
        return r.getJour().getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.FRENCH) + " " + JOUR.format(r.getJour()) + " à "
                + HEURE.format(r.getHeureDebut()) + " avec " + MedecinsService.nom(r.getMedecin());
    }

    private static String minuscule(String statut) { return StatutRendezVous.lire(statut).toLowerCase(Locale.FRENCH); }

    private Rdv vue(RendezVous r) { return vues(List.of(r)).getFirst(); }

    private List<Rdv> vues(List<RendezVous> liste) {
        if (liste.isEmpty()) return List.of();
        Map<Long, Patient> fiches = new HashMap<>();
        patients.findAllById(liste.stream().map(r -> r.getPatient().getId()).distinct().toList()).forEach(p -> fiches.put(p.getId(), p));
        return liste.stream().map(r -> {
            Patient p = fiches.get(r.getPatient().getId());
            Utilisateur m = r.getMedecin();
            String nom = p == null ? "Patient" : ((p.getPrenom() == null ? "" : p.getPrenom()) + " " + (p.getNom() == null ? "" : p.getNom())).strip();
            return new Rdv(r.getId(), r.getJour(), r.getHeureDebut(), r.getHeureFin(), StatutRendezVous.lire(r.getStatut()), r.getDescription(),
                    m == null ? null : m.getId(), m == null ? null : MedecinsService.nom(m), r.getPatient().getId(), nom,
                    p == null ? null : p.getNumeroDossier(), p == null ? null : p.getPhone(), r.getEmploiDuTemps() == null, r.getMotifAnnulation(),
                    r.getTicketId(), r.getRappeleLe(), r.getRappelePar(), r.getPatient().getId().equals(r.getCreeParId()));
        }).toList();
    }

    static LocalDate aujourdhui() { return LocalDate.now(ZONE); }

    private static String texte(String t, int max) {
        if (t == null || t.isBlank()) return null;
        if (t.strip().length() > max) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long (" + max + " caractères au plus).");
        return t.strip();
    }

    private static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }
}
