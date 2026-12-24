package Gestion.Clinique.Samake.Reeducation;

import Gestion.Clinique.Samake.Dossier.Cim10Repository;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.ReglementFacture.Mode;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Reeducation.BilanReeducation.Type;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Facturation;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Specialite;
import Gestion.Clinique.Samake.Reeducation.ProgrammeReeducation.Statut;
import Gestion.Clinique.Samake.Reeducation.SeanceReeducation.Technique;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import Gestion.Clinique.Samake.Repository.UtilisateurRepository;
import Gestion.Clinique.Samake.Service.FacturationService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Centre de rééducation et de kinésithérapie : programmes prescrits, planning des séances, séances réalisées
 * (techniques, douleur avant et après), bilans comparables et encaissements (à la séance, en avance ou au forfait).
 * Les alertes (absences répétées, fin de prescription, douleur qui ne baisse pas, reste à payer) sont calculées à chaque lecture.
 */
@Service
@Transactional(readOnly = true)
public class ReeducationService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    static final Set<String> ROLES_THERAPEUTES = Set.of("KINESITHERAPEUTE", "MEDECIN", "ADMIN");
    private static final List<SeanceReeducation.Statut> ACTIFS = List.of(SeanceReeducation.Statut.PLANIFIEE, SeanceReeducation.Statut.REALISEE);
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ProgrammeReeducationRepository programmes;
    private final SeanceReeducationRepository seances;
    private final BilanReeducationRepository bilans;
    private final ReglementReeducationRepository reglements;
    private final PatientRepository patients;
    private final UtilisateurRepository utilisateurs;
    private final RoleRepository roles;
    private final ObjectifReeducationRepository objectifs;
    private final Cim10Repository cim10;

    public ReeducationService(ProgrammeReeducationRepository programmes, SeanceReeducationRepository seances, BilanReeducationRepository bilans,
                              ReglementReeducationRepository reglements, PatientRepository patients, UtilisateurRepository utilisateurs,
                              RoleRepository roles, ObjectifReeducationRepository objectifs, Cim10Repository cim10) {
        this.objectifs = objectifs;
        this.cim10 = cim10;
        this.programmes = programmes;
        this.seances = seances;
        this.bilans = bilans;
        this.reglements = reglements;
        this.patients = patients;
        this.utilisateurs = utilisateurs;
        this.roles = roles;
    }

    // ---------------------------------------------------------------- Lecture

    public References references() {
        return new References(
                Arrays.stream(Specialite.values()).map(s -> new Libelle(s.name(), s.libelle)).toList(),
                Arrays.stream(Technique.values()).map(t -> new Libelle(t.name(), t.libelle)).toList(),
                Arrays.stream(ProgrammeReeducation.Cote.values()).map(c -> new Libelle(c.name(), c.libelle)).toList(),
                ReferentielReeducation.CIF, ReferentielReeducation.QUALIFICATIFS,
                Arrays.stream(ReferentielReeducation.Groupe.values()).map(g -> new Libelle(g.name(), g.libelle)).toList(),
                ReferentielReeducation.MESURES, ReferentielReeducation.ITEMS_BARTHEL, ReferentielReeducation.GAS,
                Arrays.stream(ProgrammeReeducation.MotifSortie.values()).map(m -> new MotifSortieVue(m.name(), m.libelle, m.bilanFinalExige)).toList(),
                Arrays.stream(ProgrammeReeducation.EtatSortie.values()).map(e -> new Libelle(e.name(), e.libelle)).toList(),
                Arrays.stream(ObjectifReeducation.Statut.values()).map(e -> new Libelle(e.name(), e.libelle)).toList());
    }

    /** Kinésithérapeutes, médecins et administrateurs de la structure qui peuvent recevoir des séances. */
    public List<Therapeute> therapeutes() {
        List<Therapeute> liste = new ArrayList<>();
        for (String role : List.of("KINESITHERAPEUTE", "MEDECIN", "ADMIN")) {
            roles.findByNom(role).ifPresent(r -> utilisateurs.findByRoleType(r).forEach(u -> liste.add(new Therapeute(u.getId(), nom(u), role))));
        }
        liste.sort(Comparator.comparing((Therapeute t) -> !"KINESITHERAPEUTE".equals(t.role())).thenComparing(Therapeute::nom,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return liste;
    }

    /** Tableau du centre : séances du jour, programmes à surveiller, chiffres du jour et du mois. */
    public Tableau tableau() {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        List<ProgrammeReeducation> suivis = programmes.parStatuts(List.of(Statut.EN_COURS, Statut.SUSPENDU));
        List<Resume> resumes = resumes(suivis, maintenant);
        List<SeanceDuJour> duJour = planningDu(aujourdHui, null);

        LocalDate debutMois = aujourdHui.withDayOfMonth(1);
        List<SeanceReeducation> duMois = seances.entre(debutMois.atStartOfDay(), aujourdHui.plusDays(1).atStartOfDay());
        int realiseesMois = (int) duMois.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).count();
        int absentsMois = (int) duMois.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.ABSENT).count();
        Integer presence = realiseesMois + absentsMois == 0 ? null : Math.round(100f * realiseesMois / (realiseesMois + absentsMois));
        long encaisseMois = reglements.findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
                debutMois.atStartOfDay(ZONE).toInstant(), aujourdHui.plusDays(1).atStartOfDay(ZONE).toInstant())
                .stream().mapToLong(e -> e.getMontant()).sum();

        Indicateurs indicateurs = new Indicateurs(
                (int) suivis.stream().filter(ProgrammeReeducation::actif).count(),
                duJour.size(),
                (int) duJour.stream().filter(s -> s.statut() == SeanceReeducation.Statut.REALISEE).count(),
                (int) duJour.stream().filter(s -> s.statut() == SeanceReeducation.Statut.ABSENT).count(),
                realiseesMois, presence, encaisseMois,
                resumes.stream().mapToLong(Resume::reste).sum());

        Map<String, long[]> parTherapeute = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        duJour.stream().filter(s -> s.statut() != SeanceReeducation.Statut.ANNULEE).forEach(s -> {
            long[] c = parTherapeute.computeIfAbsent(s.therapeuteNom() == null ? "Non attribuées" : s.therapeuteNom(), k -> new long[2]);
            c[0]++;
            if (s.statut() == SeanceReeducation.Statut.REALISEE) c[1]++;
        });
        List<Charge> charges = parTherapeute.entrySet().stream()
                .map(e -> new Charge(e.getKey(), (int) e.getValue()[0], (int) e.getValue()[1])).toList();

        List<Resume> aSuivre = resumes.stream().filter(r -> r.alertes().stream().anyMatch(a -> a.niveau() != Niveau.INFO))
                .sorted(Comparator.comparing((Resume r) -> r.alertes().stream().noneMatch(a -> a.niveau() == Niveau.DANGER))
                        .thenComparing(Resume::id, Comparator.reverseOrder()))
                .toList();
        return new Tableau(aujourdHui, indicateurs, duJour, aSuivre, charges);
    }

    /** Planning d'une journée, éventuellement limité à un thérapeute. */
    public List<SeanceDuJour> planningDu(LocalDate jour, Long therapeuteId) {
        LocalDate date = jour == null ? LocalDate.now(ZONE) : jour;
        List<SeanceReeducation> liste = seances.entre(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        if (liste.isEmpty()) return List.of();
        Map<Long, List<SeanceReeducation>> parProgramme = seances.desProgrammes(liste.stream().map(s -> s.getProgramme().getId())
                .collect(Collectors.toSet())).stream().collect(Collectors.groupingBy(s -> s.getProgramme().getId()));
        return liste.stream().filter(s -> therapeuteId == null || therapeuteId.equals(s.getTherapeuteId())).map(s -> {
            ProgrammeReeducation p = s.getProgramme();
            Map<Long, Integer> numeros = numeros(parProgramme.getOrDefault(p.getId(), List.of()));
            return new SeanceDuJour(s.getId(), p.getId(), patient(p.getPatient()), p.getIndication(), p.getSpecialite(), s.getDebut(),
                    duree(s), s.getTherapeuteId(), s.getTherapeuteNom(), s.getStatut(), numeros.getOrDefault(s.getId(), 0), p.prevues(),
                    p.getStatut());
        }).toList();
    }

    public ListeProgrammes rechercher(Statut statut, String recherche, int page) {
        String motif = "%" + (recherche == null ? "" : recherche.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        Page<ProgrammeReeducation> resultat = programmes.rechercher(statut, motif, PageRequest.of(Math.max(0, page), 20));
        return new ListeProgrammes(resumes(resultat.getContent(), LocalDateTime.now(ZONE)), resultat.getNumber(),
                resultat.getTotalPages(), resultat.getTotalElements());
    }

    /** Pour la caisse : tous les patients qui doivent encore de l'argent, programme en cours ou terminé, plus gros montant d'abord. */
    public List<Resume> aRegler() {
        return resumes(programmes.nonSoldes(null), LocalDateTime.now(ZONE)).stream()
                .filter(r -> r.reste() > 0).sorted(Comparator.comparingLong(Resume::reste).reversed()).toList();
    }

    /**
     * Ce que la caisse doit savoir de chaque programme non soldé (d'un patient, ou de tous si {@code patientId} est nul) :
     * tout est lu ensemble, la file de la caisse reste rapide même avec des centaines de programmes à régler.
     */
    public List<ProgrammeDu> dus(Long patientId) {
        List<ProgrammeReeducation> liste = programmes.nonSoldes(patientId);
        if (liste.isEmpty()) return List.of();
        List<Long> ids = liste.stream().map(ProgrammeReeducation::getId).toList();
        Map<Long, List<SeanceReeducation>> parSeance = seances.desProgrammes(ids).stream().collect(Collectors.groupingBy(s -> s.getProgramme().getId()));
        Map<Long, List<ReglementReeducation>> parReglement = reglements.desProgrammes(ids).stream()
                .collect(Collectors.groupingBy(r -> r.getProgramme().getId()));
        return liste.stream().map(p -> {
            List<SeanceReeducation> s = parSeance.getOrDefault(p.getId(), List.of());
            Caisse caisse = caisse(p, s, parReglement.getOrDefault(p.getId(), List.of()));
            return new ProgrammeDu(p.getId(), p.getPatient().getId(), p.getIndication() == null ? p.getSpecialite().libelle : p.getIndication(),
                    compteurs(p, s), p.facturationEffective(), p.tarif(), p.getMontantForfait(), caisse.du(), caisse.encaisse(), caisse.reste(),
                    caisse.encaissable(), p.getCreeLe());
        }).filter(d -> d.reste() > 0).toList();
    }

    public List<Resume> duPatient(Long patientId) {
        return resumes(programmes.findByPatient_IdOrderByIdDesc(patientId), LocalDateTime.now(ZONE));
    }

    public Dossier dossier(Long id) {
        return vue(programmes.findById(id).orElseThrow(ReeducationService::introuvable));
    }

    // ---------------------------------------------------------------- Programme

    @Transactional
    public Dossier ouvrir(FicheProgramme fiche, Utilisateur auteur) {
        if (fiche == null || fiche.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le patient.");
        Patient patient = patients.findById(fiche.patientId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patient introuvable."));
        ProgrammeReeducation programme = new ProgrammeReeducation(patient, auteur == null ? null : auteur.getId());
        renseigner(programme, fiche, 0);
        return vue(programmes.saveAndFlush(programme));
    }

    @Transactional
    public Dossier modifier(Long id, FicheProgramme fiche) {
        ProgrammeReeducation programme = verrouiller(id);
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est clôturé : il ne peut plus être modifié.");
        if (fiche == null) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
        List<SeanceReeducation> liste = seances.findByProgramme_IdOrderByDebutAscIdAsc(id);
        boolean dejaRealisees = liste.stream().anyMatch(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE);
        Facturation demandee = fiche.facturation() == null ? Facturation.A_LA_SEANCE : fiche.facturation();
        if (dejaRealisees && demandee != programme.facturationEffective()) {
            throw erreur(HttpStatus.CONFLICT, "Des séances sont déjà réalisées : le mode de facturation ne peut plus changer.");
        }
        renseigner(programme, fiche, (int) liste.stream().filter(SeanceReeducation::occupe).count());
        return vue(programme);
    }

    private void renseigner(ProgrammeReeducation programme, FicheProgramme fiche, int seancesOccupees) {
        Specialite specialite = fiche.specialite() == null ? Specialite.AUTRE : fiche.specialite();
        String indication = texte(fiche.indication(), 300, "Indiquez le motif de la rééducation (diagnostic ou indication).");
        int prevues = entierRequis(fiche.seancesPrevues(), 1, 200, "Le nombre de séances prescrites va de 1 à 200.");
        if (prevues < seancesOccupees) {
            throw erreur(HttpStatus.CONFLICT, seancesOccupees + " séances sont déjà planifiées ou faites : le programme ne peut pas en prévoir moins.");
        }
        Integer parSemaine = entier(fiche.seancesParSemaine(), 1, 7, "De 1 à 7 séances par semaine.");
        Integer dureeMinutes = entier(fiche.dureeSeanceMinutes(), 10, 240, "La durée d’une séance va de 10 à 240 minutes.");
        Facturation facturation = fiche.facturation() == null ? Facturation.A_LA_SEANCE : fiche.facturation();
        long tarif = montant(fiche.tarifSeance(), true, "Le tarif de la séance doit être un nombre entier de FCFA.");
        Long forfait = null;
        if (facturation == Facturation.FORFAIT) {
            forfait = montant(fiche.montantForfait(), false, "Indiquez le montant du forfait, en FCFA.");
        }
        LocalDate debut = fiche.dateDebut() == null ? LocalDate.now(ZONE) : fiche.dateDebut();
        if (fiche.datePrescription() != null && fiche.datePrescription().isAfter(LocalDate.now(ZONE))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de prescription ne peut pas être dans le futur.");
        }
        Utilisateur therapeute = therapeute(fiche.therapeuteId());
        String code = optionnel(fiche.diagnosticCode(), 10);
        String libelleDiagnostic = null;
        if (code != null) {
            var diagnostic = cim10.findById(code.toUpperCase(Locale.ROOT))
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Code CIM-10 inconnu : " + fiche.diagnosticCode() + "."));
            code = diagnostic.getCode();
            libelleDiagnostic = diagnostic.getLibelle();
        }
        programme.preciser(code, libelleDiagnostic, fiche.cote(), optionnel(fiche.precautions(), 500));
        programme.renseigner(specialite, indication, optionnel(fiche.zone(), 80), optionnel(fiche.prescripteur(), 120),
                Boolean.TRUE.equals(fiche.prescriptionRecue()), fiche.datePrescription(), therapeute == null ? null : therapeute.getId(),
                nom(therapeute), optionnel(fiche.objectifs(), 1000), prevues, parSemaine == null ? 3 : parSemaine,
                dureeMinutes == null ? 45 : dureeMinutes, tarif, facturation, forfait, debut);
    }

    @Transactional
    public Dossier changerStatut(Long id, ChangementStatut demande, Utilisateur auteur) {
        ProgrammeReeducation programme = verrouiller(id);
        if (demande == null || demande.statut() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le nouvel état du programme.");
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est déjà clôturé.");
        Statut cible = demande.statut();
        if (cible == programme.getStatut()) return vue(programme);
        if (cible == Statut.TERMINE) {
            throw erreur(HttpStatus.BAD_REQUEST, "Pour terminer la prise en charge, remplissez la fiche de sortie (motif, état du patient, consignes).");
        }
        String motif = optionnel(demande.motif(), 300);
        if ((cible == Statut.SUSPENDU || cible == Statut.ABANDONNE) && motif == null) {
            throw erreur(HttpStatus.BAD_REQUEST, cible == Statut.SUSPENDU ? "Indiquez pourquoi le programme est suspendu."
                    : "Indiquez pourquoi le programme est abandonné.");
        }
        programme.changerStatut(cible, motif, optionnel(demande.conclusion(), 1000), LocalDate.now(ZONE));
        if (cible != Statut.EN_COURS) {
            String raison = switch (cible) {
                case SUSPENDU -> "Programme suspendu";
                case TERMINE -> "Programme terminé";
                default -> "Programme abandonné";
            };
            Long auteurId = auteur == null ? null : auteur.getId();
            seances.findByProgramme_IdOrderByDebutAscIdAsc(id).stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE)
                    .forEach(s -> s.annuler(raison, auteurId));
        }
        return vue(programme);
    }

    // ---------------------------------------------------------------- Séances

    @Transactional
    public Dossier planifier(Long id, FicheSeance fiche) {
        ProgrammeReeducation programme = programmeActif(id);
        if (fiche == null || fiche.debut() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la date et l’heure de la séance.");
        List<SeanceReeducation> liste = seances.findByProgramme_IdOrderByDebutAscIdAsc(id);
        quota(programme, liste, 1);
        int duree = dureeDe(fiche.dureeMinutes(), programme);
        Utilisateur therapeute = fiche.therapeuteId() == null ? null : therapeute(fiche.therapeuteId());
        Long therapeuteId = therapeute != null ? therapeute.getId() : programme.getTherapeuteId();
        String therapeuteNom = therapeute != null ? nom(therapeute) : programme.getTherapeuteNom();
        LocalDateTime debut = fiche.debut().withSecond(0).withNano(0);
        libre(debut, duree, therapeuteId, programme.getPatient().getId(), null);
        seances.saveAndFlush(new SeanceReeducation(programme, debut, duree, therapeuteId, therapeuteNom));
        return vue(programme);
    }

    /** Planifie une série : les jours de la semaine choisis, à la même heure, jusqu'au nombre de séances demandé. */
    @Transactional
    public Dossier planifierSerie(Long id, Planification demande) {
        ProgrammeReeducation programme = programmeActif(id);
        if (demande == null || demande.jours() == null || demande.jours().isEmpty()) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez au moins un jour de la semaine.");
        }
        if (demande.heure() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez l’heure des séances.");
        List<SeanceReeducation> liste = seances.findByProgramme_IdOrderByDebutAscIdAsc(id);
        int disponibles = programme.prevues() - (int) liste.stream().filter(SeanceReeducation::occupe).count();
        if (disponibles <= 0) {
            throw erreur(HttpStatus.CONFLICT, "Toutes les séances prescrites sont déjà planifiées : augmentez le nombre de séances du programme.");
        }
        int nombre = demande.nombre() == null ? disponibles : entierRequis(demande.nombre(), 1, 100, "Le nombre de séances va de 1 à 100.");
        quota(programme, liste, nombre);
        int duree = dureeDe(demande.dureeMinutes(), programme);
        Utilisateur therapeute = demande.therapeuteId() == null ? null : therapeute(demande.therapeuteId());
        Long therapeuteId = therapeute != null ? therapeute.getId() : programme.getTherapeuteId();
        String therapeuteNom = therapeute != null ? nom(therapeute) : programme.getTherapeuteNom();
        Set<DayOfWeek> jours = EnumSet.copyOf(demande.jours());
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDate jour = demande.aPartirDu() == null ? aujourdHui : demande.aPartirDu();
        if (jour.isBefore(aujourdHui)) throw erreur(HttpStatus.BAD_REQUEST, "La série ne peut pas commencer dans le passé.");
        LocalTime heure = demande.heure().withSecond(0).withNano(0);
        List<SeanceReeducation> nouvelles = new ArrayList<>();
        for (int i = 0; i < 400 && nouvelles.size() < nombre; i++, jour = jour.plusDays(1)) {
            if (!jours.contains(jour.getDayOfWeek())) continue;
            LocalDateTime debut = jour.atTime(heure);
            libre(debut, duree, therapeuteId, programme.getPatient().getId(), null);
            for (SeanceReeducation n : nouvelles) {
                if (n.getDebut().equals(debut)) throw erreur(HttpStatus.CONFLICT, "Deux séances de la série tombent au même moment.");
            }
            nouvelles.add(new SeanceReeducation(programme, debut, duree, therapeuteId, therapeuteNom));
        }
        seances.saveAllAndFlush(nouvelles);
        return vue(programme);
    }

    @Transactional
    public Dossier realiser(Long seanceId, Realisation fiche, Utilisateur auteur) {
        SeanceReeducation seance = seance(seanceId);
        ProgrammeReeducation programme = programmeActif(seance.getProgramme().getId());
        if (seance.getStatut() != SeanceReeducation.Statut.PLANIFIEE) {
            throw erreur(HttpStatus.CONFLICT, "Seule une séance planifiée peut être marquée comme faite.");
        }
        if (seance.getDebut().toLocalDate().isAfter(LocalDate.now(ZONE))) {
            throw erreur(HttpStatus.CONFLICT, "Cette séance est prévue le " + seance.getDebut().format(JOUR) + " : elle ne peut pas déjà être faite.");
        }
        if (fiche == null || fiche.techniques() == null || fiche.techniques().stream().noneMatch(Objects::nonNull)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Cochez au moins une technique utilisée pendant la séance.");
        }
        String techniques = fiche.techniques().stream().filter(Objects::nonNull).distinct().map(Enum::name).collect(Collectors.joining(","));
        Integer avant = entier(fiche.douleurAvant(), 0, 10, "La douleur se note de 0 (aucune) à 10 (maximale).");
        Integer apres = entier(fiche.douleurApres(), 0, 10, "La douleur se note de 0 (aucune) à 10 (maximale).");
        long tarif = programme.facturationEffective() == Facturation.A_LA_SEANCE ? programme.tarif() : 0;
        boolean soignant = auteur != null && auteur.getRoleType() != null && ("KINESITHERAPEUTE".equals(auteur.getRoleType().getNom())
                || "MEDECIN".equals(auteur.getRoleType().getNom()));
        seance.realiser(techniques, avant, apres, optionnel(fiche.observations(), 1000), optionnel(fiche.exercicesDomicile(), 500), tarif,
                auteur == null ? null : auteur.getId(), soignant ? auteur.getId() : null, soignant ? nom(auteur) : null);
        seances.flush();
        return vue(programme);
    }

    @Transactional
    public Dossier absence(Long seanceId, Motif demande) {
        SeanceReeducation seance = seance(seanceId);
        ProgrammeReeducation programme = verrouiller(seance.getProgramme().getId());
        if (seance.getStatut() != SeanceReeducation.Statut.PLANIFIEE) {
            throw erreur(HttpStatus.CONFLICT, "Seule une séance planifiée peut être notée « patient absent ».");
        }
        if (seance.getDebut().toLocalDate().isAfter(LocalDate.now(ZONE))) {
            throw erreur(HttpStatus.CONFLICT, "Cette séance n’a pas encore eu lieu : déplacez-la ou annulez-la.");
        }
        seance.absent(demande == null ? null : optionnel(demande.motif(), 300));
        return vue(programme);
    }

    @Transactional
    public Dossier annuler(Long seanceId, Motif demande, Utilisateur auteur) {
        SeanceReeducation seance = seance(seanceId);
        ProgrammeReeducation programme = verrouiller(seance.getProgramme().getId());
        String motif = demande == null ? null : optionnel(demande.motif(), 300);
        switch (seance.getStatut()) {
            case ANNULEE -> { return vue(programme); }
            case REALISEE -> {
                boolean autorise = auteur != null && auteur.getAuthorities().stream().anyMatch(a -> "REEDUCATION.UPDATE".equals(a.getAuthority()));
                if (!autorise) throw erreur(HttpStatus.FORBIDDEN, "Annuler une séance déjà faite demande le droit « Rééducation : modifier ».");
                // Ce qui a été payé pour cette séance reste au crédit du patient (avance) et couvrira la suivante.
                if (motif == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi la séance faite est annulée.");
            }
            default -> { }
        }
        if (motif == null) motif = "Annulée";
        seance.annuler(motif, auteur == null ? null : auteur.getId());
        return vue(programme);
    }

    @Transactional
    public Dossier deplacer(Long seanceId, FicheSeance fiche) {
        SeanceReeducation seance = seance(seanceId);
        ProgrammeReeducation programme = programmeActif(seance.getProgramme().getId());
        if (seance.getStatut() != SeanceReeducation.Statut.PLANIFIEE) throw erreur(HttpStatus.CONFLICT, "Seule une séance planifiée peut être déplacée.");
        if (fiche == null || fiche.debut() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la nouvelle date et heure.");
        int duree = fiche.dureeMinutes() == null ? duree(seance) : dureeDe(fiche.dureeMinutes(), programme);
        Utilisateur therapeute = fiche.therapeuteId() == null ? null : therapeute(fiche.therapeuteId());
        Long therapeuteId = therapeute != null ? therapeute.getId() : seance.getTherapeuteId();
        String therapeuteNom = therapeute != null ? nom(therapeute) : seance.getTherapeuteNom();
        LocalDateTime debut = fiche.debut().withSecond(0).withNano(0);
        libre(debut, duree, therapeuteId, programme.getPatient().getId(), seance.getId());
        seance.deplacer(debut, duree, therapeuteId, therapeuteNom);
        return vue(programme);
    }

    // ---------------------------------------------------------------- Bilans

    @Transactional
    public Dossier bilan(Long id, FicheBilan fiche, Utilisateur auteur) {
        ProgrammeReeducation programme = verrouiller(id);
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est clôturé.");
        if (fiche == null || fiche.type() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le type de bilan (initial, intermédiaire ou final).");
        List<BilanReeducation> existants = bilans.findByProgramme_IdOrderByFaitLeAscIdAsc(id);
        if (fiche.type() == Type.INITIAL && existants.stream().anyMatch(b -> b.getType() == Type.INITIAL)) {
            throw erreur(HttpStatus.CONFLICT, "Le bilan initial est déjà fait : choisissez un bilan intermédiaire, ou corrigez le bilan initial.");
        }
        if (fiche.type() == Type.FINAL && existants.stream().anyMatch(b -> b.getType() == Type.FINAL)) {
            throw erreur(HttpStatus.CONFLICT, "Le bilan final est déjà fait : corrigez-le plutôt que d’en faire un second.");
        }
        BilanReeducation bilan = new BilanReeducation(programme, fiche.type(), auteur == null ? null : auteur.getId(), nom(auteur));
        remplir(bilan, fiche, false);
        bilans.saveAndFlush(bilan);
        return vue(programme);
    }

    /** Corrige un bilan déjà enregistré (mesures, cotations, synthèse) tant que le programme n'est pas clôturé. */
    @Transactional
    public Dossier modifierBilan(Long bilanId, FicheBilan fiche) {
        BilanReeducation bilan = bilans.findById(bilanId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Bilan introuvable."));
        ProgrammeReeducation programme = verrouiller(bilan.getProgramme().getId());
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est clôturé : ses bilans ne peuvent plus être corrigés.");
        if (fiche == null) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez les valeurs saisies.");
        remplir(bilan, fiche, true);
        bilans.flush();
        return vue(programme);
    }

    /** Valide les mesures (référentiel commun) et les cotations CIF, puis remplit le bilan. */
    private void remplir(BilanReeducation bilan, FicheBilan fiche, boolean modification) {
        Map<String, Double> mesures = new LinkedHashMap<>();
        if (fiche.mesures() != null) {
            for (Map.Entry<String, BigDecimal> e : fiche.mesures().entrySet()) {
                if (e.getValue() == null) continue;
                ReferentielReeducation.Mesure mesure = ReferentielReeducation.mesure(e.getKey())
                        .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Mesure inconnue : " + e.getKey() + "."));
                double valeur = e.getValue().doubleValue();
                if (!mesure.valide(valeur)) {
                    throw erreur(HttpStatus.BAD_REQUEST, mesure.libelle() + " : valeur hors limites (" + valeurLisible(mesure.min()) + " à "
                            + valeurLisible(mesure.max()) + (mesure.unite().isBlank() ? "" : " " + mesure.unite()) + ").");
                }
                mesures.put(mesure.code(), valeur);
            }
        }
        Integer douleur = entier(fiche.douleur(), 0, 10, "La douleur se note de 0 (aucune) à 10 (maximale).");
        if (douleur != null && !mesures.containsKey("EVA")) mesures.put("EVA", douleur.doubleValue());
        if (mesures.containsKey("EVA")) douleur = mesures.get("EVA").intValue();
        Integer marche = entier(fiche.perimetreMarche(), 0, 100_000, "Le périmètre de marche se note en mètres.");
        if (marche != null && !mesures.containsKey("PERIMETRE")) mesures.put("PERIMETRE", marche.doubleValue());
        if (mesures.containsKey("PERIMETRE")) marche = mesures.get("PERIMETRE").intValue();
        Integer autonomie = entier(fiche.autonomie(), 0, 100, "Le score d’autonomie va de 0 à 100.");
        Integer barthel = ReferentielReeducation.barthel(mesures);
        if (barthel != null) autonomie = barthel;
        Integer amplitude = entier(fiche.amplitude(), 0, 360, "L’amplitude se mesure en degrés, de 0 à 360.");
        Integer force = entier(fiche.force(), 0, 5, "La force se cote de 0 à 5 (échelle MRC).");

        List<BilanReeducation.CotationCif> cotations = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        if (fiche.cotations() != null) {
            for (FicheCotation c : fiche.cotations()) {
                if (c == null || c.code() == null || c.qualificatif() == null) continue;
                ReferentielReeducation.CategorieCif categorie = ReferentielReeducation.cif(c.code())
                        .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Catégorie CIF inconnue : " + c.code() + "."));
                if (!vus.add(categorie.code())) throw erreur(HttpStatus.BAD_REQUEST, "La catégorie " + categorie.code() + " est cotée deux fois.");
                int q = c.qualificatif();
                if (!(q >= 0 && q <= 4) && q != 8 && q != 9) {
                    throw erreur(HttpStatus.BAD_REQUEST, "Qualificatif CIF invalide pour " + categorie.code() + " : 0 à 4, 8 (non précisé) ou 9 (sans objet).");
                }
                Boolean facilitateur = categorie.composante() == ReferentielReeducation.Composante.e ? Boolean.TRUE.equals(c.facilitateur()) : null;
                cotations.add(new BilanReeducation.CotationCif(categorie.code(), q, facilitateur, optionnel(c.note(), 200)));
            }
        }
        String test = optionnel(fiche.testFonctionnel(), 200);
        String commentaire = optionnel(fiche.commentaire(), 1000);
        String synthese = optionnel(fiche.synthese(), 2000);
        String attentes = optionnel(fiche.attentesPatient(), 500);
        if (mesures.isEmpty() && cotations.isEmpty() && Stream.of(amplitude, force, autonomie).allMatch(Objects::isNull)
                && test == null && commentaire == null && synthese == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez au moins une mesure, une cotation CIF ou la synthèse du bilan.");
        }
        bilan.renseigner(mesures, cotations, douleur, amplitude, force, autonomie, marche, test, commentaire, synthese, attentes, modification);
    }

    private static String valeurLisible(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v).replace('.', ',');
    }

    // ---------------------------------------------------------------- Caisse

    @Transactional
    public Dossier encaisser(Long id, FacturationService.Encaissement demande, Long caissier) {
        ProgrammeReeducation programme = verrouiller(id);
        if (demande == null || demande.reference() == null || demande.mode() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un montant et un mode de règlement.");
        }
        long montant = montant(demande.montant(), false, "Le montant doit être un nombre entier de FCFA.");
        String externe = demande.referenceExterne() == null ? null : demande.referenceExterne().strip();
        if (externe != null && externe.isEmpty()) externe = null;
        if (externe != null && externe.length() > 80) throw erreur(HttpStatus.BAD_REQUEST, "Référence de transaction trop longue.");
        if (externe == null && (demande.mode() == Mode.MOBILE_MONEY || demande.mode() == Mode.VIREMENT)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la référence de la transaction (SMS de l’opérateur ou avis de virement).");
        }
        String reference = demande.reference().toString();
        List<ReglementReeducation> existants = reglements.findByProgramme_IdOrderByIdAsc(id);
        var precedent = existants.stream().filter(r -> reference.equals(r.getReferenceSaisie())).findFirst();
        if (precedent.isPresent()) {
            if (precedent.get().getMontant() != montant || precedent.get().getMode() != demande.mode()) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre règlement.");
            }
            return vue(programme);
        }
        Caisse caisse = caisse(programme, seances.findByProgramme_IdOrderByDebutAscIdAsc(id), existants);
        if (montant > caisse.encaissable()) {
            throw erreur(HttpStatus.CONFLICT, caisse.encaissable() == 0 ? "Rien à encaisser : le programme est entièrement réglé."
                    : "Le montant dépasse ce qui peut être encaissé (" + caisse.encaissable() + " FCFA au plus).");
        }
        reglements.saveAndFlush(new ReglementReeducation(programme, reference, montant, demande.mode(), caissier, externe));
        return vue(programme);
    }

    @Transactional
    public Dossier annulerReglement(Long id, Long reglementId, FacturationService.Annulation demande, Long caissier) {
        ProgrammeReeducation programme = verrouiller(id);
        String motif = texte(demande == null ? null : demande.motif(), 300, "Indiquez le motif de l’annulation.");
        ReglementReeducation reglement = reglements.findByProgramme_IdOrderByIdAsc(id).stream()
                .filter(r -> r.getId().equals(reglementId)).findFirst()
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Règlement introuvable."));
        if (reglement.getAnnuleLe() == null) reglement.annuler(caissier, motif);
        return vue(programme);
    }

    // ---------------------------------------------------------------- Calculs

    /**
     * Ce que le patient doit : à la séance, la somme des séances faites (tarif figé) ; au forfait, tout le forfait.
     * Il peut payer d'avance jusqu'au total prévu du programme (séances restantes comprises).
     */
    static Caisse caisse(ProgrammeReeducation programme, List<SeanceReeducation> liste, List<ReglementReeducation> paiements) {
        long encaisse = paiements.stream().filter(r -> r.getAnnuleLe() == null).mapToLong(ReglementReeducation::getMontant).sum();
        long du;
        long prevu;
        if (programme.facturationEffective() == Facturation.FORFAIT) {
            du = programme.getMontantForfait() == null ? 0 : programme.getMontantForfait();
            prevu = du;
        } else {
            du = liste.stream().mapToLong(SeanceReeducation::montant).sum();
            long realisees = liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).count();
            long aVenir = programme.clos() ? 0 : Math.max(0, programme.prevues() - realisees);
            prevu = du + aVenir * programme.tarif();
        }
        long encaissable = Math.max(0, Math.max(du, prevu) - encaisse);
        return new Caisse(prevu, du, encaisse, Math.max(0, du - encaisse), Math.max(0, encaisse - du), encaissable);
    }

    private void quota(ProgrammeReeducation programme, List<SeanceReeducation> liste, int ajout) {
        int occupees = (int) liste.stream().filter(SeanceReeducation::occupe).count();
        if (occupees + ajout > programme.prevues()) {
            int place = Math.max(0, programme.prevues() - occupees);
            throw erreur(HttpStatus.CONFLICT, place == 0
                    ? "Les " + programme.prevues() + " séances prescrites sont déjà planifiées ou faites : augmentez le nombre de séances du programme (nouvelle prescription)."
                    : "Il ne reste que " + place + " séance(s) à planifier sur les " + programme.prevues() + " prescrites.");
        }
    }

    /** Le thérapeute et le patient doivent être libres sur tout le créneau. */
    private void libre(LocalDateTime debut, int duree, Long therapeuteId, Long patientId, Long exclue) {
        LocalDateTime fin = debut.plusMinutes(duree);
        List<SeanceReeducation> proches = seances.autour(debut.minusHours(5), fin, therapeuteId == null ? -1L : therapeuteId, patientId, ACTIFS);
        for (SeanceReeducation s : proches) {
            if (s.getId().equals(exclue) || !s.fin().isAfter(debut)) continue;
            String quand = s.getDebut().format(JOUR) + " à " + s.getDebut().format(HEURE);
            if (s.getProgramme().getPatient().getId().equals(patientId)) {
                throw erreur(HttpStatus.CONFLICT, "Le patient a déjà une séance le " + quand + ".");
            }
            throw erreur(HttpStatus.CONFLICT, "Créneau déjà pris : " + (s.getTherapeuteNom() == null ? "le thérapeute" : s.getTherapeuteNom())
                    + " reçoit " + nomPatient(s.getProgramme().getPatient()) + " le " + quand + ".");
        }
    }

    private Dossier vue(ProgrammeReeducation programme) {
        LocalDateTime maintenant = LocalDateTime.now(ZONE);
        List<SeanceReeducation> liste = seances.findByProgramme_IdOrderByDebutAscIdAsc(programme.getId());
        List<BilanReeducation> faits = bilans.findByProgramme_IdOrderByFaitLeAscIdAsc(programme.getId());
        List<ReglementReeducation> paiements = reglements.findByProgramme_IdOrderByIdAsc(programme.getId());
        Caisse caisse = caisse(programme, liste, paiements);
        Compteurs compteurs = compteurs(programme, liste);
        Map<Long, Integer> numeros = numeros(liste);
        List<VueSeance> vues = liste.stream().map(s -> new VueSeance(s.getId(), numeros.getOrDefault(s.getId(), 0), s.getDebut(), duree(s),
                s.getTherapeuteId(), s.getTherapeuteNom(), s.getStatut(), techniques(s.getTechniques()), s.getDouleurAvant(), s.getDouleurApres(),
                s.getObservations(), s.getExercicesDomicile(), s.montant(), s.getMotifAnnulation(), s.getRealiseeLe())).toList();
        List<VueBilan> vuesBilans = faits.stream().map(b -> new VueBilan(b.getId(), b.getType(), b.getFaitLe(), b.getAuteurNom(), b.getDouleur(),
                b.getAmplitude(), b.getForce(), b.getAutonomie(), b.getPerimetreMarche(), b.getTestFonctionnel(), b.getCommentaire(),
                new LinkedHashMap<>(b.getMesures()), List.copyOf(b.getCotations()), b.getSynthese(), b.getAttentesPatient(), b.getModifieLe(),
                ReferentielReeducation.barthel(b.getMesures()))).toList();
        List<ObjectifReeducation> buts = objectifs.findByProgramme_IdOrderByIdAsc(programme.getId());
        List<VueObjectif> vuesObjectifs = buts.stream().map(o -> new VueObjectif(o.getId(), o.getLibelle(), o.getCodeCif(),
                o.getCodeCif() == null ? null : ReferentielReeducation.cif(o.getCodeCif()).map(ReferentielReeducation.CategorieCif::libelle).orElse(null),
                o.getQualificatifInitial(), o.getQualificatifCible(), o.getHorizon(), o.getEcheance(), o.getStatut(), o.getStatut().libelle,
                o.getGas(), o.getQualificatifAtteint(), o.getEvalueLe(), o.getCommentaire(),
                o.getStatut() == ObjectifReeducation.Statut.EN_COURS && o.getEcheance() != null && o.getEcheance().isBefore(maintenant.toLocalDate())))
                .toList();
        EvolutionReeducation.Evolution evolution = EvolutionReeducation.calculer(faits, buts);
        Patient patient = programme.getPatient();
        return new Dossier(programme.getId(), patient(patient), programme.getSpecialite(), programme.getSpecialite().libelle,
                programme.getIndication(), programme.getZone(), programme.getPrescripteur(), Boolean.TRUE.equals(programme.getPrescriptionRecue()),
                programme.getDatePrescription(), programme.getTherapeuteId(), programme.getTherapeuteNom(), programme.getObjectifs(),
                programme.getSeancesParSemaine(), programme.duree(), programme.getStatut(), programme.getDateDebut(), programme.getDateFin(),
                programme.getMotifStatut(), programme.getConclusion(), compteurs,
                new VueFacturation(programme.facturationEffective(), programme.tarif(), programme.getMontantForfait(), caisse.prevu(), caisse.du(),
                        caisse.encaisse(), caisse.reste(), caisse.avance(), caisse.encaissable(), paiements.stream().map(Recu::new).toList()),
                vues, vuesBilans, alertes(programme, liste, faits, caisse, maintenant, buts), prochaine(liste, maintenant), programme.getCreeLe(),
                programme.getDiagnosticCode(), programme.getDiagnosticLibelle(), programme.getCote(),
                programme.getCote() == null ? null : programme.getCote().libelle, programme.getPrecautions(), programme.getPrescriptionId(),
                programme.getMotifSortie() == null ? null : new VueSortie(programme.getMotifSortie(), programme.getMotifSortie().libelle,
                        programme.getEtatSortie(), programme.getEtatSortie() == null ? null : programme.getEtatSortie().libelle,
                        programme.getRecommandations(), programme.getProgrammeDomicile(), programme.getOrientation()),
                vuesObjectifs, evolution, assiduite(liste));
    }

    private List<Resume> resumes(List<ProgrammeReeducation> liste, LocalDateTime maintenant) {
        if (liste.isEmpty()) return List.of();
        List<Long> ids = liste.stream().map(ProgrammeReeducation::getId).toList();
        Map<Long, List<SeanceReeducation>> parSeance = seances.desProgrammes(ids).stream().collect(Collectors.groupingBy(s -> s.getProgramme().getId()));
        Map<Long, List<BilanReeducation>> parBilan = bilans.findByProgramme_IdIn(ids).stream().collect(Collectors.groupingBy(b -> b.getProgramme().getId()));
        Map<Long, List<ReglementReeducation>> parReglement = reglements.desProgrammes(ids).stream()
                .collect(Collectors.groupingBy(r -> r.getProgramme().getId()));
        Map<Long, List<ObjectifReeducation>> parObjectif = objectifs.findByProgramme_IdIn(ids).stream()
                .collect(Collectors.groupingBy(o -> o.getProgramme().getId()));
        return liste.stream().map(p -> {
            List<SeanceReeducation> s = parSeance.getOrDefault(p.getId(), List.of());
            Caisse caisse = caisse(p, s, parReglement.getOrDefault(p.getId(), List.of()));
            List<SeanceReeducation> faites = s.stream().filter(x -> x.getStatut() == SeanceReeducation.Statut.REALISEE).toList();
            Integer initiale = faites.stream().map(SeanceReeducation::getDouleurAvant).filter(Objects::nonNull).findFirst().orElse(null);
            Integer actuelle = null;
            for (SeanceReeducation x : faites) if (x.getDouleurApres() != null) actuelle = x.getDouleurApres();
            return new Resume(p.getId(), patient(p.getPatient()), p.getSpecialite(), p.getIndication(), p.getTherapeuteNom(), p.getStatut(),
                    p.getDateDebut(), compteurs(p, s), caisse.reste(), prochaine(s, maintenant), initiale, actuelle,
                    alertes(p, s, parBilan.getOrDefault(p.getId(), List.of()), caisse, maintenant,
                            parObjectif.getOrDefault(p.getId(), List.of())));
        }).toList();
    }

    private static Compteurs compteurs(ProgrammeReeducation programme, List<SeanceReeducation> liste) {
        int realisees = 0, planifiees = 0, absents = 0, annulees = 0;
        for (SeanceReeducation s : liste) {
            switch (s.getStatut()) {
                case REALISEE -> realisees++;
                case PLANIFIEE -> planifiees++;
                case ABSENT -> absents++;
                case ANNULEE -> annulees++;
            }
        }
        return new Compteurs(programme.prevues(), realisees, planifiees, absents, annulees,
                Math.max(0, programme.prevues() - realisees), Math.max(0, programme.prevues() - realisees - planifiees));
    }

    /** Numéro de séance (1, 2, 3…) parmi les séances faites ou planifiées, dans l'ordre du calendrier. */
    private static Map<Long, Integer> numeros(List<SeanceReeducation> liste) {
        Map<Long, Integer> numeros = new HashMap<>();
        int n = 0;
        for (SeanceReeducation s : liste.stream().sorted(Comparator.comparing(SeanceReeducation::getDebut).thenComparing(SeanceReeducation::getId)).toList()) {
            if (s.occupe()) numeros.put(s.getId(), ++n);
        }
        return numeros;
    }

    private static LocalDateTime prochaine(List<SeanceReeducation> liste, LocalDateTime maintenant) {
        return liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE && !s.getDebut().isBefore(maintenant.minusMinutes(30)))
                .map(SeanceReeducation::getDebut).min(Comparator.naturalOrder()).orElse(null);
    }

    static List<Alerte> alertes(ProgrammeReeducation programme, List<SeanceReeducation> liste, List<BilanReeducation> faits, Caisse caisse,
                                LocalDateTime maintenant, List<ObjectifReeducation> buts) {
        List<Alerte> alertes = new ArrayList<>();
        List<SeanceReeducation> ordre = liste.stream().sorted(Comparator.comparing(SeanceReeducation::getDebut)).toList();
        List<SeanceReeducation> faites = ordre.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).toList();
        boolean actif = programme.actif();

        // Douleur : comparée entre le début du traitement et les dernières séances.
        Integer initiale = faites.stream().map(SeanceReeducation::getDouleurAvant).filter(Objects::nonNull).findFirst().orElse(null);
        List<Integer> dernieres = faites.stream().map(SeanceReeducation::getDouleurApres).filter(Objects::nonNull).toList();
        if (initiale != null && !dernieres.isEmpty()) {
            int actuelle = dernieres.get(dernieres.size() - 1);
            if (actuelle >= initiale + 2) {
                alertes.add(new Alerte(Niveau.DANGER, "La douleur augmente (" + initiale + "/10 au début, " + actuelle
                        + "/10 maintenant) : revoir le patient avec le médecin prescripteur."));
            } else if (faites.size() >= 4 && actuelle >= initiale && actuelle >= 4) {
                alertes.add(new Alerte(Niveau.ATTENTION, "Pas d’amélioration de la douleur après " + faites.size()
                        + " séances : réévaluer le programme."));
            }
        }

        // Absences : deux rendez-vous manqués de suite font craindre un abandon.
        int suite = 0;
        for (int i = ordre.size() - 1; i >= 0; i--) {
            SeanceReeducation s = ordre.get(i);
            if (s.getStatut() == SeanceReeducation.Statut.ANNULEE || s.getStatut() == SeanceReeducation.Statut.PLANIFIEE) continue;
            if (s.getStatut() == SeanceReeducation.Statut.ABSENT) suite++; else break;
        }
        if (actif && suite >= 2) alertes.add(new Alerte(Niveau.ATTENTION, suite + " absences de suite : appelez le patient pour éviter l’abandon."));

        long aRenseigner = ordre.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE
                && s.fin().isBefore(maintenant.minusMinutes(30))).count();
        if (actif && aRenseigner > 0) {
            alertes.add(new Alerte(Niveau.ATTENTION, aRenseigner + " séance(s) passée(s) à renseigner : faite ou patient absent."));
        }

        if (actif) {
            int restantes = Math.max(0, programme.prevues() - faites.size());
            if (restantes == 0) {
                alertes.add(new Alerte(Niveau.ATTENTION, "Toutes les séances prescrites sont faites : faites le bilan final et clôturez, ou prolongez avec une nouvelle prescription."));
            } else if (restantes <= 2) {
                alertes.add(new Alerte(Niveau.INFO, "Plus que " + restantes + " séance(s) : prévoyez le bilan final ou le renouvellement de la prescription."));
            }
            boolean planifiee = ordre.stream().anyMatch(s -> s.getStatut() == SeanceReeducation.Statut.PLANIFIEE && s.getDebut().isAfter(maintenant));
            if (restantes > 0 && !planifiee) alertes.add(new Alerte(Niveau.INFO, "Aucune séance à venir n’est planifiée."));
            if (faits.stream().noneMatch(b -> b.getType() == Type.INITIAL)) {
                alertes.add(new Alerte(faites.size() >= 2 ? Niveau.ATTENTION : Niveau.INFO,
                        "Bilan initial à faire : il sert de référence pour mesurer les progrès."));
            } else if (buts.isEmpty()) {
                alertes.add(new Alerte(Niveau.INFO, "Aucun objectif fixé : définissez avec le patient 2 ou 3 objectifs mesurables."));
            }
            long echus = buts.stream().filter(o -> o.getStatut() == ObjectifReeducation.Statut.EN_COURS && o.getEcheance() != null
                    && o.getEcheance().isBefore(maintenant.toLocalDate())).count();
            if (echus > 0) alertes.add(new Alerte(Niveau.ATTENTION, echus + " objectif(s) arrivé(s) à échéance : évaluez-les (échelle GAS)."));
            // Bilan intermédiaire conseillé à mi-parcours d'un programme d'au moins 10 séances.
            if (programme.prevues() >= 10 && faites.size() >= programme.prevues() / 2
                    && faits.stream().noneMatch(b -> b.getType() != Type.INITIAL)) {
                alertes.add(new Alerte(Niveau.INFO, "Mi-parcours atteint : un bilan intermédiaire permet d’ajuster le programme."));
            }
            if (!Boolean.TRUE.equals(programme.getPrescriptionRecue())) {
                alertes.add(new Alerte(Niveau.INFO, "Prescription médicale non reçue : demandez-la au patient (exigée par les assurances)."));
            }
        }
        if (programme.getStatut() == Statut.SUSPENDU) {
            alertes.add(new Alerte(Niveau.INFO, "Programme suspendu" + (programme.getMotifStatut() == null ? "." : " : " + programme.getMotifStatut())));
        }
        if (caisse.reste() > 0) alertes.add(new Alerte(Niveau.ATTENTION, "Reste à payer : " + format(caisse.reste()) + " FCFA."));
        return alertes;
    }

    /** Assiduité : séances faites sur séances faites ou manquées, en pourcentage. */
    private static Integer assiduite(List<SeanceReeducation> liste) {
        long faites = liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.REALISEE).count();
        long absents = liste.stream().filter(s -> s.getStatut() == SeanceReeducation.Statut.ABSENT).count();
        return faites + absents == 0 ? null : Math.round(100f * faites / (faites + absents));
    }

    /** Programme verrouillé pour les services voisins (prescriptions, objectifs, sortie). */
    ProgrammeReeducation programmeVerrouille(Long id) { return verrouiller(id); }

    Dossier vuePour(ProgrammeReeducation programme) { return vue(programme); }

    // ---------------------------------------------------------------- Outils

    private ProgrammeReeducation verrouiller(Long id) {
        return programmes.verrouiller(id).orElseThrow(ReeducationService::introuvable);
    }

    private ProgrammeReeducation programmeActif(Long id) {
        ProgrammeReeducation programme = verrouiller(id);
        if (programme.getStatut() == Statut.SUSPENDU) throw erreur(HttpStatus.CONFLICT, "Ce programme est suspendu : reprenez-le d’abord.");
        if (programme.clos()) throw erreur(HttpStatus.CONFLICT, "Ce programme est clôturé.");
        return programme;
    }

    private SeanceReeducation seance(Long id) {
        return seances.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Séance introuvable."));
    }

    private Utilisateur therapeute(Long id) {
        if (id == null) return null;
        Utilisateur u = utilisateurs.findById(id).orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Thérapeute introuvable."));
        if (u.getRoleType() == null || !ROLES_THERAPEUTES.contains(u.getRoleType().getNom())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez un kinésithérapeute ou un médecin de la structure.");
        }
        return u;
    }

    private static int duree(SeanceReeducation s) { return s.getDureeMinutes() == null ? 45 : s.getDureeMinutes(); }

    private static int dureeDe(BigDecimal valeur, ProgrammeReeducation programme) {
        Integer duree = entier(valeur, 10, 240, "La durée d’une séance va de 10 à 240 minutes.");
        return duree == null ? programme.duree() : duree;
    }

    private static List<Technique> techniques(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        List<Technique> liste = new ArrayList<>();
        for (String code : csv.split(",")) {
            try { liste.add(Technique.valueOf(code.strip())); } catch (IllegalArgumentException ignore) { /* technique retirée */ }
        }
        return liste;
    }

    private static VuePatient patient(Patient p) {
        return new VuePatient(p.getId(), nomPatient(p), p.getNumeroDossier(), p.getAgeActuel(), p.getSexe(), p.getPhone());
    }

    private static String nomPatient(Patient p) {
        String nom = Stream.of(p.getPrenom(), p.getNom()).filter(Objects::nonNull).collect(Collectors.joining(" ")).trim();
        return nom.isEmpty() ? "Patient n° " + p.getId() : nom;
    }

    static String nom(Utilisateur u) {
        if (u == null) return null;
        String nom = Stream.of(u.getPrenom(), u.getNom()).filter(Objects::nonNull).collect(Collectors.joining(" ")).trim();
        if (nom.isEmpty()) nom = u.getEmail();
        return nom != null && nom.length() > 120 ? nom.substring(0, 120) : nom;
    }

    private static String format(long montant) {
        return String.format(Locale.FRANCE, "%,d", montant).replace(' ', ' ').replace(' ', ' ');
    }

    static Integer entier(BigDecimal valeur, int min, int max, String message) {
        if (valeur == null) return null;
        try {
            int nombre = valeur.intValueExact();
            if (nombre < min || nombre > max) throw new ArithmeticException();
            return nombre;
        } catch (ArithmeticException e) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
    }

    static int entierRequis(BigDecimal valeur, int min, int max, String message) {
        Integer nombre = entier(valeur, min, max, message);
        if (nombre == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return nombre;
    }

    static long montant(BigDecimal valeur, boolean zeroPermis, String message) {
        if (valeur == null && zeroPermis) return 0;
        BigDecimal minimum = zeroPermis ? BigDecimal.ZERO : BigDecimal.ONE;
        if (valeur == null || valeur.compareTo(minimum) < 0 || valeur.compareTo(BigDecimal.valueOf(10_000_000_000L)) > 0
                || valeur.stripTrailingZeros().scale() > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
        return valeur.longValueExact();
    }

    static String texte(String valeur, int maximum, String message) {
        String texte = optionnel(valeur, maximum);
        if (texte == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return texte;
    }

    static String optionnel(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        String texte = valeur.strip();
        if (texte.length() > maximum) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long : " + maximum + " caractères au maximum.");
        return texte;
    }

    private static ResponseStatusException introuvable() { return erreur(HttpStatus.NOT_FOUND, "Programme de rééducation introuvable."); }

    static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }

    // ---------------------------------------------------------------- Échanges

    public enum Niveau { INFO, ATTENTION, DANGER }

    public record Libelle(String code, String libelle) {}
    public record MotifSortieVue(String code, String libelle, boolean bilanFinalExige) {}
    public record References(List<Libelle> specialites, List<Libelle> techniques, List<Libelle> cotes,
                             List<ReferentielReeducation.CategorieCif> cif, List<ReferentielReeducation.Qualificatif> qualificatifs,
                             List<Libelle> groupes, List<ReferentielReeducation.Mesure> mesures, List<String> itemsBarthel,
                             List<ReferentielReeducation.Choix> gas, List<MotifSortieVue> motifsSortie, List<Libelle> etatsSortie,
                             List<Libelle> statutsObjectif) {}
    public record Therapeute(Long id, String nom, String role) {}

    public record FicheProgramme(Long patientId, Specialite specialite, String indication, String zone, String prescripteur,
                                 Boolean prescriptionRecue, LocalDate datePrescription, Long therapeuteId, String objectifs,
                                 BigDecimal seancesPrevues, BigDecimal seancesParSemaine, BigDecimal dureeSeanceMinutes,
                                 BigDecimal tarifSeance, Facturation facturation, BigDecimal montantForfait, LocalDate dateDebut,
                                 String diagnosticCode, ProgrammeReeducation.Cote cote, String precautions) {}
    public record ChangementStatut(Statut statut, String motif, String conclusion) {}
    public record FicheSeance(LocalDateTime debut, BigDecimal dureeMinutes, Long therapeuteId) {}
    public record Planification(LocalDate aPartirDu, List<DayOfWeek> jours, LocalTime heure, BigDecimal nombre, BigDecimal dureeMinutes,
                                Long therapeuteId) {}
    public record Realisation(List<Technique> techniques, BigDecimal douleurAvant, BigDecimal douleurApres, String observations,
                              String exercicesDomicile) {}
    public record Motif(String motif) {}
    public record FicheBilan(Type type, BigDecimal douleur, BigDecimal amplitude, BigDecimal force, BigDecimal autonomie,
                             BigDecimal perimetreMarche, String testFonctionnel, String commentaire, Map<String, BigDecimal> mesures,
                             List<FicheCotation> cotations, String synthese, String attentesPatient) {}
    public record FicheCotation(String code, Integer qualificatif, Boolean facilitateur, String note) {}

    record Caisse(long prevu, long du, long encaisse, long reste, long avance, long encaissable) {}

    public record Alerte(Niveau niveau, String message) {}
    public record VuePatient(Long id, String nom, String numeroDossier, Integer age, String sexe, String telephone) {}
    public record Compteurs(int prevues, int realisees, int planifiees, int absents, int annulees, int restantes, int aPlanifier) {}
    public record VueSeance(Long id, int numero, LocalDateTime debut, int dureeMinutes, Long therapeuteId, String therapeuteNom,
                            SeanceReeducation.Statut statut, List<Technique> techniques, Integer douleurAvant, Integer douleurApres,
                            String observations, String exercicesDomicile, long montant, String motif, Instant realiseeLe) {}
    public record VueBilan(Long id, Type type, Instant faitLe, String auteur, Integer douleur, Integer amplitude, Integer force,
                           Integer autonomie, Integer perimetreMarche, String testFonctionnel, String commentaire, Map<String, Double> mesures,
                           List<BilanReeducation.CotationCif> cotations, String synthese, String attentesPatient, Instant modifieLe,
                           Integer barthel) {}
    public record VueObjectif(Long id, String libelle, String codeCif, String libelleCif, Integer qualificatifInitial, Integer qualificatifCible,
                              ObjectifReeducation.Horizon horizon, LocalDate echeance, ObjectifReeducation.Statut statut, String statutLibelle,
                              Integer gas, Integer qualificatifAtteint, LocalDate evalueLe, String commentaire, boolean echu) {}
    public record VueSortie(ProgrammeReeducation.MotifSortie motif, String motifLibelle, ProgrammeReeducation.EtatSortie etat, String etatLibelle,
                            String recommandations, String programmeDomicile, String orientation) {}
    public record Recu(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.RECU_KINE) Long id, long montant, Mode mode, Instant datePaiement, Long caissierId, String referenceExterne,
                       Instant annuleLe, Long annulePar, String motifAnnulation) {
        Recu(ReglementReeducation r) {
            this(r.getId(), r.getMontant(), r.getMode(), r.getDatePaiement(), r.getCaissierId(), r.getReferenceExterne(),
                    r.getAnnuleLe(), r.getAnnulePar(), r.getMotifAnnulation());
        }
    }
    public record VueFacturation(Facturation mode, long tarifSeance, Long forfait, long totalPrevu, long du, long encaisse, long reste,
                                 long avance, long encaissable, List<Recu> paiements) {}
    public record Dossier(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.REEDUCATION) Long id, VuePatient patient, Specialite specialite, String specialiteLibelle, String indication, String zone,
                          String prescripteur, boolean prescriptionRecue, LocalDate datePrescription, Long therapeuteId, String therapeuteNom,
                          String objectifs, Integer seancesParSemaine, int dureeSeanceMinutes, Statut statut, LocalDate dateDebut,
                          LocalDate dateFin, String motifStatut, String conclusion, Compteurs compteurs, VueFacturation facturation,
                          List<VueSeance> seances, List<VueBilan> bilans, List<Alerte> alertes, LocalDateTime prochaineSeance, Instant creeLe,
                          String diagnosticCode, String diagnosticLibelle, ProgrammeReeducation.Cote cote, String coteLibelle, String precautions,
                          Long prescriptionId, VueSortie sortie, List<VueObjectif> objectifsSuivis, EvolutionReeducation.Evolution evolution,
                          Integer assiduite) {}
    public record ProgrammeDu(Long id, Long patientId, String objet, Compteurs compteurs, Facturation mode, long tarifSeance, Long forfait,
                              long du, long encaisse, long reste, long encaissable, Instant creeLe) {}
    public record Resume(Long id, VuePatient patient, Specialite specialite, String indication, String therapeuteNom, Statut statut,
                         LocalDate dateDebut, Compteurs compteurs, long reste, LocalDateTime prochaineSeance, Integer douleurInitiale,
                         Integer douleurActuelle, List<Alerte> alertes) {}
    public record ListeProgrammes(List<Resume> contenu, int page, int pages, long total) {}
    public record SeanceDuJour(Long id, Long programmeId, VuePatient patient, String indication, Specialite specialite, LocalDateTime debut,
                               int dureeMinutes, Long therapeuteId, String therapeuteNom, SeanceReeducation.Statut statut, int numero,
                               int prevues, Statut statutProgramme) {}
    public record Indicateurs(int programmesEnCours, int seancesDuJour, int realiseesDuJour, int absentsDuJour, int realiseesDuMois,
                              Integer tauxPresence, long encaisseDuMois, long resteAPayer) {}
    public record Charge(String therapeute, int seances, int realisees) {}
    public record Tableau(LocalDate jour, Indicateurs indicateurs, List<SeanceDuJour> aujourdhui, List<Resume> aSuivre, List<Charge> charges) {}
}
