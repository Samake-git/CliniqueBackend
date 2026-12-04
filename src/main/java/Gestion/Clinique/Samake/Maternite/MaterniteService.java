package Gestion.Clinique.Samake.Maternite;

import Gestion.Clinique.Samake.Dossier.DossierPatientService;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Maternite.Accouchement.Delivrance;
import Gestion.Clinique.Samake.Maternite.Accouchement.EtatMere;
import Gestion.Clinique.Samake.Maternite.Accouchement.Mode;
import Gestion.Clinique.Samake.Maternite.Accouchement.Perinee;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Allaitement;
import Gestion.Clinique.Samake.Maternite.ConsultationPostnatale.Lochies;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Presentation;
import Gestion.Clinique.Samake.Maternite.ConsultationPrenatale.Proteinurie;
import Gestion.Clinique.Samake.Maternite.Grossesse.Risque;
import Gestion.Clinique.Samake.Maternite.Grossesse.Statut;
import Gestion.Clinique.Samake.Maternite.NouveauNe.Issue;
import Gestion.Clinique.Samake.Maternite.NouveauNe.Sexe;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.StatusCompte;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.PatientRepository;
import Gestion.Clinique.Samake.Repository.RoleRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Maternite.Saisie.*;

/**
 * Maternité : suivi des grossesses (consultations prénatales), accouchement et nouveau-nés, suites de couches.
 * Les alertes sont calculées à chaque lecture à partir des dernières données saisies.
 */
@Service
@Transactional(readOnly = true)
public class MaterniteService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    private static final int SEMAINE = 7;
    private static final SecureRandom HASARD = new SecureRandom();

    private final GrossesseRepository grossesses;
    private final ConsultationPrenataleRepository prenatales;
    private final AccouchementRepository accouchements;
    private final NouveauNeRepository nouveauNes;
    private final ConsultationPostnataleRepository postnatales;
    private final PatientRepository patients;
    private final SejourRepository sejours;
    private final RoleRepository roles;
    private final PasswordEncoder encodeur;
    private final DossierPatientService dossiers;

    public MaterniteService(GrossesseRepository grossesses, ConsultationPrenataleRepository prenatales, AccouchementRepository accouchements,
                            NouveauNeRepository nouveauNes, ConsultationPostnataleRepository postnatales, PatientRepository patients,
                            SejourRepository sejours, RoleRepository roles, PasswordEncoder encodeur, DossierPatientService dossiers) {
        this.grossesses = grossesses;
        this.prenatales = prenatales;
        this.accouchements = accouchements;
        this.nouveauNes = nouveauNes;
        this.postnatales = postnatales;
        this.patients = patients;
        this.sejours = sejours;
        this.roles = roles;
        this.encodeur = encodeur;
        this.dossiers = dossiers;
    }

    // ---------------------------------------------------------------- Lecture

    /** Tableau de la maternité : grossesses en cours, issues récentes et chiffres du mois. */
    public Tableau tableau() {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        List<Grossesse> enCours = grossesses.enCours(PageRequest.of(0, 1000));
        List<Grossesse> terminees = grossesses.termineesDepuis(aujourdHui.minusDays(60), PageRequest.of(0, 200));
        List<Long> ids = new ArrayList<>();
        enCours.forEach(g -> ids.add(g.getId()));
        terminees.forEach(g -> ids.add(g.getId()));
        Map<Long, List<ConsultationPrenatale>> cpn = ids.isEmpty() ? Map.of() : prenatales.desGrossesses(ids).stream()
                .collect(Collectors.groupingBy(c -> c.getGrossesse().getId()));
        Map<Long, Accouchement> parGrossesse = ids.isEmpty() ? Map.of() : accouchements.findByGrossesse_IdIn(ids).stream()
                .collect(Collectors.toMap(a -> a.getGrossesse().getId(), Function.identity()));
        Map<Long, List<NouveauNe>> enfants = parGrossesse.isEmpty() ? Map.of() : nouveauNes.findByAccouchement_IdIn(
                        parGrossesse.values().stream().map(Accouchement::getId).toList()).stream()
                .collect(Collectors.groupingBy(n -> n.getAccouchement().getId()));

        List<Resume> resumesEnCours = enCours.stream()
                .map(g -> resume(g, cpn.getOrDefault(g.getId(), List.of()), null, List.of(), aujourdHui)).toList();
        List<Resume> resumesTerminees = terminees.stream().map(g -> {
            Accouchement a = parGrossesse.get(g.getId());
            return resume(g, cpn.getOrDefault(g.getId(), List.of()), a, a == null ? List.of() : enfants.getOrDefault(a.getId(), List.of()), aujourdHui);
        }).toList();

        LocalDate debutMois = aujourdHui.withDayOfMonth(1);
        List<Accouchement> duMois = accouchements.entre(debutMois.atStartOfDay(ZONE).toInstant(), aujourdHui.plusDays(1).atStartOfDay(ZONE).toInstant());
        List<NouveauNe> naissances = duMois.isEmpty() ? List.of()
                : nouveauNes.findByAccouchement_IdIn(duMois.stream().map(Accouchement::getId).toList());
        Indicateurs indicateurs = new Indicateurs(enCours.size(),
                (int) resumesEnCours.stream().filter(r -> !r.termePrevu().isAfter(aujourdHui.plusDays(14))).count(),
                (int) resumesEnCours.stream().filter(r -> r.alertes().stream().anyMatch(a -> a.niveau() == Niveau.DANGER)).count(),
                (int) resumesEnCours.stream().filter(r -> aujourdHui.equals(r.prochainRendezVous())).count(),
                duMois.size(), (int) naissances.stream().filter(NouveauNe::vivant).count(),
                (int) duMois.stream().filter(a -> a.getMode() == Mode.CESARIENNE).count());
        return new Tableau(aujourdHui, indicateurs, resumesEnCours, resumesTerminees);
    }

    public Dossier dossier(Long id) {
        return vue(grossesses.findById(id).orElseThrow(MaterniteService::introuvable));
    }

    public List<Resume> dePatiente(Long patientId) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        return grossesses.dePatiente(patientId).stream().map(g -> {
            Accouchement a = accouchements.findByGrossesse_Id(g.getId()).orElse(null);
            return resume(g, actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId())), a,
                    a == null ? List.of() : nouveauNes.findByAccouchement_IdOrderByRangAsc(a.getId()), aujourdHui);
        }).toList();
    }

    // ---------------------------------------------------------------- Grossesse

    @Transactional
    public Dossier ouvrir(FicheGrossesse fiche, Utilisateur auteur) {
        if (fiche.patientId() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la patiente.");
        Patient patient = patients.findById(fiche.patientId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Patiente introuvable."));
        if (patient.getSexe() != null && java.util.Set.of("HOMME", "M", "MASCULIN").contains(patient.getSexe().trim().toUpperCase(java.util.Locale.ROOT))) throw erreur(HttpStatus.BAD_REQUEST, "Ce dossier est celui d’un homme.");
        if (grossesses.existsByPatient_IdAndStatut(patient.getId(), Statut.EN_COURS)) {
            throw erreur(HttpStatus.CONFLICT, "Cette patiente a déjà une grossesse en cours : ouvrez-la depuis la liste.");
        }
        Grossesse grossesse = new Grossesse(patient, auteur.getId());
        renseigner(grossesse, fiche);
        return vue(grossesses.saveAndFlush(grossesse));
    }

    @Transactional
    public Dossier modifier(Long id, FicheGrossesse fiche) {
        Grossesse grossesse = enCours(id);
        renseigner(grossesse, fiche);
        return vue(grossesses.saveAndFlush(grossesse));
    }

    @Transactional
    public Dossier interrompre(Long id, Interruption demande) {
        Grossesse grossesse = enCours(id);
        LocalDate jour = demande.date() == null ? LocalDate.now(ZONE) : demande.date();
        if (jour.isAfter(LocalDate.now(ZONE)) || jour.isBefore(grossesse.debut())) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date.");
        grossesse.interrompre(jour, texte(demande.motif(), 300,
                "Indiquez le motif : fausse couche, grossesse extra-utérine, interruption thérapeutique, transfert…"));
        grossesses.flush();
        return vue(grossesse);
    }

    private static void renseigner(Grossesse grossesse, FicheGrossesse fiche) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDate ddr = fiche.ddr();
        if (ddr != null && (ddr.isAfter(aujourdHui) || ddr.isBefore(aujourdHui.minusWeeks(45)))) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date des dernières règles doit dater de moins de 45 semaines.");
        }
        LocalDate terme = fiche.termePrevu() != null ? fiche.termePrevu() : ddr == null ? null : ddr.plusDays(Grossesse.DUREE_JOURS);
        if (terme == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez la date des dernières règles ou le terme prévu à l’échographie.");
        if (terme.isBefore(aujourdHui.minusWeeks(5)) || terme.isAfter(aujourdHui.plusWeeks(42))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le terme prévu doit se situer entre 5 semaines passées et 42 semaines à venir.");
        }
        int gestite = entierRequis(fiche.gestite(), 1, 25, "La gestité (nombre de grossesses, celle-ci comprise) va de 1 à 25.");
        int parite = valeur(entier(fiche.parite(), 0, 24, "La parité va de 0 à 24."));
        int vivants = valeur(entier(fiche.enfantsVivants(), 0, 30, "Le nombre d’enfants vivants va de 0 à 30."));
        int avortements = valeur(entier(fiche.avortements(), 0, 24, "Le nombre d’avortements va de 0 à 24."));
        int cesariennes = valeur(entier(fiche.cesariennes(), 0, 10, "Le nombre de césariennes va de 0 à 10."));
        if (parite + avortements > gestite - 1) {
            throw erreur(HttpStatus.BAD_REQUEST, "Parité et avortements dépassent les grossesses antérieures (gestité − 1).");
        }
        if (cesariennes > parite) throw erreur(HttpStatus.BAD_REQUEST, "Il ne peut y avoir plus de césariennes que d’accouchements.");
        Set<Risque> risques = EnumSet.noneOf(Risque.class);
        if (fiche.risques() != null) fiche.risques().stream().filter(Objects::nonNull).forEach(risques::add);
        if (cesariennes > 0) risques.add(Risque.UTERUS_CICATRICIEL);
        if (parite >= 5) risques.add(Risque.GRANDE_MULTIPARE);
        grossesse.renseigner(ddr, terme, gestite, parite, vivants, avortements, cesariennes, risques, optionnel(fiche.antecedents(), 1000));
    }

    // ---------------------------------------------------------------- Consultations prénatales

    @Transactional
    public Dossier consultationPrenatale(Long id, FicheCpn fiche, Utilisateur auteur) {
        Grossesse grossesse = enCours(id);
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDate jour = fiche.faiteLe() == null ? aujourdHui : fiche.faiteLe();
        if (jour.isAfter(aujourdHui)) throw erreur(HttpStatus.BAD_REQUEST, "La consultation ne peut pas être datée dans le futur.");
        if (jour.isBefore(grossesse.debut())) throw erreur(HttpStatus.BAD_REQUEST, "La consultation précède le début de la grossesse.");
        Integer systolique = entier(fiche.tensionSystolique(), 60, 260, "La tension systolique va de 60 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        LocalDate rendezVous = fiche.prochainRendezVous();
        if (rendezVous != null && (!rendezVous.isAfter(jour) || rendezVous.isAfter(jour.plusDays(120)))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le prochain rendez-vous doit suivre la consultation, dans les quatre mois.");
        }
        int numero = actives(prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(id)).size() + 1;
        ConsultationPrenatale cpn = new ConsultationPrenatale(grossesse, numero, jour, auteur.getId(), nom(auteur));
        cpn.examen(decimal(fiche.poids(), 30, 200, "Le poids va de 30 à 200 kg."), systolique, diastolique,
                entier(fiche.hauteurUterine(), 4, 50, "La hauteur utérine va de 4 à 50 cm."),
                entier(fiche.bruitsCoeur(), 60, 220, "Les bruits du cœur fœtal vont de 60 à 220 battements par minute."),
                fiche.mouvementsActifs(), fiche.presentation(), fiche.oedemes(), fiche.proteinurie(),
                decimal(fiche.hemoglobine(), 2, 20, "L’hémoglobine va de 2 à 20 g/dL."));
        cpn.prevention(entier(fiche.dosePaludisme(), 1, 6, "La dose de TPI (SP) va de 1 à 6."),
                entier(fiche.doseTetanos(), 1, 5, "La dose de vaccin antitétanique va de 1 à 5."),
                Boolean.TRUE.equals(fiche.ferAcideFolique()), Boolean.TRUE.equals(fiche.moustiquaire()), Boolean.TRUE.equals(fiche.deparasitage()));
        cpn.conclure(optionnel(fiche.examens(), 500), optionnel(fiche.observations(), 1000), rendezVous);
        prenatales.saveAndFlush(cpn);
        return vue(grossesse);
    }

    @Transactional
    public Dossier annulerConsultation(Long cpnId, String motif) {
        ConsultationPrenatale cpn = prenatales.findById(cpnId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        Grossesse grossesse = enCours(cpn.getGrossesse().getId());
        if (!cpn.annulee()) cpn.annuler(texte(motif, 300, "Indiquez le motif de l’annulation."));
        prenatales.flush();
        return vue(grossesse);
    }

    // ---------------------------------------------------------------- Accouchement

    @Transactional
    public Dossier accoucher(Long id, FicheAccouchement fiche, Utilisateur auteur) {
        Grossesse grossesse = enCours(id);
        if (accouchements.findByGrossesse_Id(id).isPresent()) throw erreur(HttpStatus.CONFLICT, "L’accouchement est déjà enregistré.");
        Instant survenu = fiche.survenuLe() == null ? Instant.now() : fiche.survenuLe();
        if (survenu.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw erreur(HttpStatus.BAD_REQUEST, "L’heure de l’accouchement est dans le futur.");
        }
        LocalDate jour = LocalDate.ofInstant(survenu, ZONE);
        int age = grossesse.ageGestationnel(jour);
        if (age < 22 * SEMAINE) {
            throw erreur(HttpStatus.BAD_REQUEST, "Avant 22 semaines d’aménorrhée, enregistrez une interruption de grossesse.");
        }
        if (age > 45 * SEMAINE) throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la date : la grossesse dépasserait 45 semaines.");
        List<FicheNouveauNe> enfants = fiche.enfants() == null ? List.of() : fiche.enfants();
        if (enfants.isEmpty() || enfants.size() > 4) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez de un à quatre enfants.");
        Mode mode = requis(fiche.mode(), "Indiquez le mode d’accouchement.");
        for (FicheNouveauNe e : enfants) requis(e.sexe(), "Indiquez le sexe de chaque enfant.");
        Sejour sejour = null;
        if (fiche.sejourId() != null) {
            sejour = sejours.findById(fiche.sejourId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Séjour introuvable."));
            if (!sejour.getPatient().getId().equals(grossesse.getPatient().getId())) {
                throw erreur(HttpStatus.BAD_REQUEST, "Ce séjour n’est pas celui de la patiente.");
            }
        }
        Accouchement accouchement = new Accouchement(grossesse, survenu, age, mode,
                fiche.etatMere() == null ? EtatMere.BON : fiche.etatMere(), auteur.getId());
        accouchement.deroulement(fiche.presentation(),
                entier(fiche.dureeTravail(), 0, 4320, "La durée du travail va de 0 à 4 320 minutes (72 h)."),
                mode == Mode.CESARIENNE ? Delivrance.CESARIENNE : fiche.delivrance(),
                entier(fiche.perteSanguine(), 0, 6000, "La perte sanguine va de 0 à 6 000 mL."),
                mode == Mode.CESARIENNE ? null : fiche.perinee(), optionnel(fiche.complications(), 1000),
                optionnel(fiche.accoucheur(), 120), sejour);
        accouchements.save(accouchement);
        int rang = 0;
        for (FicheNouveauNe e : enfants) {
            rang++;
            NouveauNe enfant = new NouveauNe(accouchement, rang, e.sexe(), e.issue() == null ? Issue.VIVANT : e.issue());
            boolean vivant = enfant.vivant();
            enfant.mesures(entier(e.poids(), 300, 7000, "Le poids de naissance va de 300 à 7 000 g."),
                    decimal(e.taille(), 20, 65, "La taille de naissance va de 20 à 65 cm."),
                    decimal(e.perimetreCranien(), 18, 45, "Le périmètre crânien va de 18 à 45 cm."),
                    vivant ? entier(e.apgar1(), 0, 10, "L’Apgar se cote de 0 à 10.") : null,
                    vivant ? entier(e.apgar5(), 0, 10, "L’Apgar se cote de 0 à 10.") : null,
                    vivant ? entier(e.apgar10(), 0, 10, "L’Apgar se cote de 0 à 10.") : null);
            enfant.soins(vivant && Boolean.TRUE.equals(e.reanimation()), vivant && Boolean.TRUE.equals(e.allaitementPrecoce()),
                    vivant && Boolean.TRUE.equals(e.vitamineK()), vivant && Boolean.TRUE.equals(e.vaccinsNaissance()),
                    optionnel(e.observations(), 500));
            if (vivant && Boolean.TRUE.equals(e.creerDossier())) {
                enfant.rattacher(creerDossierEnfant(grossesse.getPatient(), e, jour, auteur));
            }
            nouveauNes.save(enfant);
        }
        grossesse.accoucher(jour);
        accouchements.flush();
        return vue(grossesse);
    }

    /** Ouvre le dossier patient du nouveau-né dans la structure, sans compte de connexion utilisable. */
    private Patient creerDossierEnfant(Patient mere, FicheNouveauNe fiche, LocalDate naissance, Utilisateur auteur) {
        Patient enfant = new Patient();
        enfant.setNom(mere.getNom());
        String prenom = optionnel(fiche.prenom(), 100);
        enfant.setPrenom(prenom != null ? prenom : "Bébé de " + Objects.requireNonNullElse(mere.getPrenom(), "la patiente"));
        enfant.setSexe(switch (fiche.sexe()) {
            case M -> "Homme";
            case F -> "Femme";
            case INDETERMINE -> "AUCUN";
        });
        enfant.setPhone(mere.getPhone());
        enfant.setAdresse(mere.getAdresse());
        enfant.setDateNaissance(naissance);
        enfant.setDateNaissanceEstimee(false);
        enfant.setAge(0);
        enfant.setContactUrgenceNom(nom(mere));
        enfant.setContactUrgenceTelephone(mere.getPhone());
        enfant.setContactUrgenceLien("Mère");
        String identifiant = "nouveau-ne-" + UUID.randomUUID() + "@keneyaso.invalid";
        enfant.setEmail(identifiant);
        enfant.setUsername(identifiant);
        byte[] secret = new byte[32];
        HASARD.nextBytes(secret);
        enfant.setPassword(encodeur.encode(Base64.getEncoder().encodeToString(secret)));
        enfant.setStatus(StatusCompte.ACTIVE);
        enfant.setRoleType(roles.findByNom("PATIENT").orElseGet(() -> roles.save(new RoleType("PATIENT"))));
        enfant.setCreateur(auteur);
        dossiers.attribuerNumero(enfant);
        return patients.save(enfant);
    }

    // ---------------------------------------------------------------- Suites de couches

    @Transactional
    public Dossier consultationPostnatale(Long id, FicheCpon fiche, Utilisateur auteur) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        if (grossesse.getStatut() != Statut.ACCOUCHEE) throw erreur(HttpStatus.CONFLICT, "Enregistrez d’abord l’accouchement.");
        LocalDate aujourdHui = LocalDate.now(ZONE);
        LocalDate jour = fiche.faiteLe() == null ? aujourdHui : fiche.faiteLe();
        if (jour.isAfter(aujourdHui) || jour.isBefore(grossesse.getFinLe())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La consultation doit être datée entre l’accouchement et aujourd’hui.");
        }
        long jours = ChronoUnit.DAYS.between(grossesse.getFinLe(), jour);
        if (jours > 365) throw erreur(HttpStatus.BAD_REQUEST, "Les suites de couches se suivent dans l’année qui suit l’accouchement.");
        Integer systolique = entier(fiche.tensionSystolique(), 60, 260, "La tension systolique va de 60 à 260 mmHg.");
        Integer diastolique = entier(fiche.tensionDiastolique(), 30, 180, "La tension diastolique va de 30 à 180 mmHg.");
        verifierTension(systolique, diastolique);
        ConsultationPostnatale cpon = new ConsultationPostnatale(grossesse, jour, (int) jours, auteur.getId(), nom(auteur));
        cpon.examen(systolique, diastolique, decimal(fiche.temperature(), 34, 43, "La température va de 34 à 43 °C."),
                fiche.involutionNormale(), fiche.lochies(), fiche.allaitement(), optionnel(fiche.planification(), 120),
                optionnel(fiche.etatEnfant(), 500), optionnel(fiche.observations(), 1000));
        postnatales.saveAndFlush(cpon);
        return vue(grossesse);
    }

    // ---------------------------------------------------------------- Vues et alertes

    private Dossier vue(Grossesse g) {
        LocalDate aujourdHui = LocalDate.now(ZONE);
        List<ConsultationPrenatale> toutes = prenatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        Accouchement accouchement = accouchements.findByGrossesse_Id(g.getId()).orElse(null);
        List<NouveauNe> enfants = accouchement == null ? List.of() : nouveauNes.findByAccouchement_IdOrderByRangAsc(accouchement.getId());
        List<ConsultationPostnatale> suites = postnatales.findByGrossesse_IdOrderByFaiteLeAscIdAsc(g.getId());
        Resume resume = resume(g, actives(toutes), accouchement, enfants, aujourdHui);
        List<Alerte> alertes = new ArrayList<>(resume.alertes());
        if (g.getStatut() == Statut.ACCOUCHEE && suites.isEmpty() && ChronoUnit.DAYS.between(g.getFinLe(), aujourdHui) <= 42) {
            alertes.add(new Alerte(Niveau.INFO, "Aucune consultation postnatale : prévoir J3, J7 à J14 et 6 semaines."));
        }
        List<Resume> autres = grossesses.dePatiente(g.getPatient().getId()).stream().filter(x -> !x.getId().equals(g.getId()))
                .map(x -> new Resume(x.getId(), x.getPatient().getId(), null, null, null, null, x.getStatut(), x.getTermePrevu(),
                        x.ageGestationnel(x.getFinLe() == null ? aujourdHui : x.getFinLe()), x.getGestite(), x.getParite(), 0, null, null,
                        List.of(), List.of(), x.getFinLe(), null, 0)).toList();
        Patient p = g.getPatient();
        VueAccouchement vueAccouchement = accouchement == null ? null : new VueAccouchement(accouchement.getId(), accouchement.getSurvenuLe(),
                accouchement.getAgeGestationnel(), accouchement.getMode(), accouchement.getPresentation(), accouchement.getDureeTravail(),
                accouchement.getDelivrance(), accouchement.getPerteSanguine(), accouchement.getPerinee(), accouchement.getEtatMere(),
                accouchement.getComplications(), accouchement.getAccoucheur(),
                accouchement.getSejour() == null ? null : accouchement.getSejour().getId(),
                enfants.stream().map(MaterniteService::vueEnfant).toList());
        return new Dossier(g.getId(), p.getId(), nom(p), p.getNumeroDossier(), p.getAgeActuel(), p.getPhone(), p.getGroupeSanguin(),
                g.getStatut(), g.getDdr(), g.getTermePrevu(), g.debut(), resume.ageGestationnel(), g.getGestite(), g.getParite(),
                g.getEnfantsVivants(), g.getAvortements(), g.getCesariennes(), g.risques().stream().map(Enum::name).toList(), g.getAntecedents(),
                g.getFinLe(), g.getMotifInterruption(), alertes, toutes.stream().map(MaterniteService::vueCpn).toList(), vueAccouchement,
                suites.stream().map(MaterniteService::vueCpon).toList(), autres, g.getOuverteLe());
    }

    private Resume resume(Grossesse g, List<ConsultationPrenatale> cpn, Accouchement accouchement, List<NouveauNe> enfants, LocalDate aujourdHui) {
        Patient p = g.getPatient();
        int age = g.ageGestationnel(g.getFinLe() == null ? aujourdHui : g.getFinLe());
        ConsultationPrenatale derniere = cpn.isEmpty() ? null : cpn.get(cpn.size() - 1);
        List<Alerte> alertes = g.enCours() ? alertesGrossesse(g, p, cpn, age, aujourdHui) : alertesIssue(accouchement, enfants);
        return new Resume(g.getId(), p.getId(), nom(p), p.getNumeroDossier(), p.getAgeActuel(), p.getPhone(), g.getStatut(), g.getTermePrevu(),
                age, g.getGestite(), g.getParite(), cpn.size(), derniere == null ? null : derniere.getFaiteLe(),
                derniere == null ? null : derniere.getProchainRendezVous(), g.risques().stream().map(Enum::name).toList(), alertes, g.getFinLe(),
                accouchement == null ? null : accouchement.getMode(), (int) enfants.stream().filter(NouveauNe::vivant).count());
    }

    static List<Alerte> alertesGrossesse(Grossesse g, Patient p, List<ConsultationPrenatale> cpn, int age, LocalDate aujourdHui) {
        List<Alerte> alertes = new ArrayList<>();
        ConsultationPrenatale derniere = cpn.isEmpty() ? null : cpn.get(cpn.size() - 1);
        if (age >= 42 * SEMAINE) alertes.add(new Alerte(Niveau.DANGER, "Terme dépassé : " + sa(age) + "."));
        else if (age >= 41 * SEMAINE) alertes.add(new Alerte(Niveau.DANGER, "41 SA atteintes : organiser la prise en charge du terme."));
        else if (age >= 37 * SEMAINE) alertes.add(new Alerte(Niveau.INFO, "Grossesse à terme."));
        if (derniere != null) {
            Integer sys = derniere.getTensionSystolique();
            Integer dia = derniere.getTensionDiastolique();
            boolean hta = sys != null && (sys >= 140 || dia >= 90);
            boolean proteines = derniere.getProteinurie() != null && derniere.getProteinurie().compareTo(Proteinurie.DEUX_CROIX) >= 0;
            if (hta && proteines) alertes.add(new Alerte(Niveau.DANGER, "Suspicion de pré-éclampsie : TA " + sys + "/" + dia + " et protéinurie."));
            else if (hta) alertes.add(new Alerte(Niveau.DANGER, "Tension élevée à la dernière CPN : " + sys + "/" + dia + " mmHg."));
            else if (proteines) alertes.add(new Alerte(Niveau.ATTENTION, "Protéinurie à la dernière CPN."));
            Integer bcf = derniere.getBruitsCoeur();
            if (bcf != null && (bcf < 110 || bcf > 160)) alertes.add(new Alerte(Niveau.DANGER, "Bruits du cœur fœtal anormaux : " + bcf + "/min."));
            Double hb = derniere.getHemoglobine();
            if (hb != null && hb < 7) alertes.add(new Alerte(Niveau.DANGER, "Anémie sévère : Hb " + hb + " g/dL."));
            else if (hb != null && hb < 11) alertes.add(new Alerte(Niveau.ATTENTION, "Anémie : Hb " + hb + " g/dL."));
            Integer hu = derniere.getHauteurUterine();
            int saCpn = derniere.getAgeGestationnel() / SEMAINE;
            if (hu != null && saCpn >= 20 && saCpn <= 36 && Math.abs(hu - (saCpn - 4)) > 4) {
                alertes.add(new Alerte(Niveau.ATTENTION, "Hauteur utérine discordante : " + hu + " cm à " + saCpn + " SA."));
            }
            if ((derniere.getPresentation() == Presentation.SIEGE || derniere.getPresentation() == Presentation.TRANSVERSE) && saCpn >= 36) {
                alertes.add(new Alerte(Niveau.ATTENTION, "Présentation non céphalique à " + saCpn + " SA."));
            }
            if (derniere.getProchainRendezVous() != null && derniere.getProchainRendezVous().isBefore(aujourdHui)) {
                alertes.add(new Alerte(Niveau.ATTENTION, "Rendez-vous de CPN manqué (prévu le " + JOUR.format(derniere.getProchainRendezVous()) + ")."));
            }
        } else if (age >= 16 * SEMAINE) {
            alertes.add(new Alerte(Niveau.ATTENTION, "Aucune consultation prénatale enregistrée."));
        }
        if (age >= 13 * SEMAINE && age < 40 * SEMAINE) {
            Optional<ConsultationPrenatale> dernierTpi = cpn.stream().filter(c -> c.getDosePaludisme() != null).reduce((a, b) -> b);
            if (dernierTpi.isEmpty() || ChronoUnit.DAYS.between(dernierTpi.get().getFaiteLe(), aujourdHui) >= 28) {
                alertes.add(new Alerte(Niveau.INFO, "TPI (sulfadoxine-pyriméthamine) à donner : dose "
                        + dernierTpi.map(c -> c.getDosePaludisme() + 1).orElse(1) + "."));
            }
        }
        Set<Risque> risques = g.risques();
        Integer ageMere = p.getAgeActuel();
        if (ageMere != null && (ageMere < 18 || ageMere > 35) && !risques.contains(Risque.AGE_EXTREME)) {
            alertes.add(new Alerte(Niveau.ATTENTION, "Âge maternel à risque : " + ageMere + " ans."));
        }
        if (!risques.isEmpty()) {
            alertes.add(new Alerte(Niveau.ATTENTION, "Grossesse à risque : "
                    + risques.stream().map(r -> r.libelle).collect(Collectors.joining(", ")) + "."));
        }
        alertes.sort(Comparator.comparing(Alerte::niveau));
        return alertes;
    }

    static List<Alerte> alertesIssue(Accouchement a, List<NouveauNe> enfants) {
        List<Alerte> alertes = new ArrayList<>();
        if (a == null) return alertes;
        if (a.hemorragie()) alertes.add(new Alerte(Niveau.DANGER, "Hémorragie du post-partum : " + a.getPerteSanguine() + " mL."));
        if (a.getEtatMere() == EtatMere.DECEDEE) alertes.add(new Alerte(Niveau.DANGER, "Décès maternel."));
        else if (a.getEtatMere() != EtatMere.BON) alertes.add(new Alerte(Niveau.ATTENTION, "Mère sous surveillance ou transférée."));
        for (NouveauNe n : enfants) {
            String qui = enfants.size() > 1 ? "Enfant " + n.getRang() + " : " : "Nouveau-né : ";
            if (!n.vivant()) {
                alertes.add(new Alerte(Niveau.DANGER, qui + (n.getIssue() == Issue.DECEDE_NEONATAL ? "décès néonatal." : "mort-né.")));
            } else {
                if (n.getApgar5() != null && n.getApgar5() < 7) alertes.add(new Alerte(Niveau.DANGER, qui + "Apgar " + n.getApgar5() + " à 5 minutes."));
                if (n.petitPoids()) alertes.add(new Alerte(Niveau.ATTENTION, qui + "petit poids de naissance (" + n.getPoids() + " g)."));
            }
        }
        alertes.sort(Comparator.comparing(Alerte::niveau));
        return alertes;
    }

    private static VueCpn vueCpn(ConsultationPrenatale c) {
        return new VueCpn(c.getId(), c.getNumero(), c.getFaiteLe(), c.getAgeGestationnel(), c.getPoids(), c.getTensionSystolique(),
                c.getTensionDiastolique(), c.getHauteurUterine(), c.getBruitsCoeur(), c.getMouvementsActifs(), c.getPresentation(), c.getOedemes(),
                c.getProteinurie(), c.getHemoglobine(), c.getDosePaludisme(), c.getDoseTetanos(), c.isFerAcideFolique(), c.isMoustiquaire(),
                c.isDeparasitage(), c.getExamens(), c.getObservations(), c.getProchainRendezVous(), c.getAuteurNom(), c.getAnnuleLe(),
                c.getMotifAnnulation());
    }

    private static VueEnfant vueEnfant(NouveauNe n) {
        Patient p = n.getPatient();
        return new VueEnfant(n.getId(), n.getRang(), n.getSexe(), n.getIssue(), n.getPoids(), n.getTaille(), n.getPerimetreCranien(),
                n.getApgar1(), n.getApgar5(), n.getApgar10(), n.isReanimation(), n.isAllaitementPrecoce(), n.isVitamineK(),
                n.isVaccinsNaissance(), n.getObservations(), p == null ? null : p.getId(), p == null ? null : nom(p),
                p == null ? null : p.getNumeroDossier());
    }

    private static VueCpon vueCpon(ConsultationPostnatale c) {
        return new VueCpon(c.getId(), c.getFaiteLe(), c.getJoursApres(), c.getTensionSystolique(), c.getTensionDiastolique(),
                c.getTemperature(), c.getInvolutionNormale(), c.getLochies(), c.getAllaitement(), c.getPlanification(), c.getEtatEnfant(),
                c.getObservations(), c.getAuteurNom());
    }

    private Grossesse enCours(Long id) {
        Grossesse grossesse = grossesses.verrouiller(id).orElseThrow(MaterniteService::introuvable);
        if (!grossesse.enCours()) throw erreur(HttpStatus.CONFLICT, "Cette grossesse est close.");
        return grossesse;
    }

    private static void verifierTension(Integer systolique, Integer diastolique) {
        if ((systolique == null) != (diastolique == null)) throw erreur(HttpStatus.BAD_REQUEST, "Saisissez les deux chiffres de la tension.");
        if (systolique != null && diastolique >= systolique) {
            throw erreur(HttpStatus.BAD_REQUEST, "La diastolique doit être inférieure à la systolique.");
        }
    }

    private static List<ConsultationPrenatale> actives(List<ConsultationPrenatale> liste) {
        return liste.stream().filter(c -> !c.annulee()).toList();
    }

    private static String sa(int jours) { return jours / SEMAINE + " SA" + (jours % SEMAINE == 0 ? "" : " + " + jours % SEMAINE + " j"); }
    private static final java.time.format.DateTimeFormatter JOUR = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.FRENCH);

    private static int valeur(Integer nombre) { return nombre == null ? 0 : nombre; }

    private static ResponseStatusException introuvable() { return erreur(HttpStatus.NOT_FOUND, "Grossesse introuvable."); }

    // ---------------------------------------------------------------- Échanges

    public enum Niveau { DANGER, ATTENTION, INFO }

    public record Alerte(Niveau niveau, String texte) { }

    public record Indicateurs(int enCours, int termeProche, int aRisque, int rendezVousDuJour, int accouchementsDuMois,
                              int naissancesVivantes, int cesariennesDuMois) { }

    public record Resume(Long id, Long patientId, String patiente, String numeroDossier, Integer age, String telephone, Statut statut,
                         LocalDate termePrevu, int ageGestationnel, int gestite, int parite, int consultations,
                         LocalDate derniereConsultation, LocalDate prochainRendezVous, List<String> risques, List<Alerte> alertes,
                         LocalDate finLe, Mode modeAccouchement, int enfantsVivants) { }

    public record Tableau(LocalDate jour, Indicateurs indicateurs, List<Resume> enCours, List<Resume> recentes) { }

    public record VueCpn(Long id, int numero, LocalDate faiteLe, int ageGestationnel, Double poids, Integer tensionSystolique,
                         Integer tensionDiastolique, Integer hauteurUterine, Integer bruitsCoeur, Boolean mouvementsActifs,
                         Presentation presentation, Boolean oedemes, Proteinurie proteinurie, Double hemoglobine, Integer dosePaludisme,
                         Integer doseTetanos, boolean ferAcideFolique, boolean moustiquaire, boolean deparasitage, String examens,
                         String observations, LocalDate prochainRendezVous, String auteur, Instant annuleLe, String motifAnnulation) { }

    public record VueEnfant(Long id, int rang, Sexe sexe, Issue issue, Integer poids, Double taille, Double perimetreCranien,
                            Integer apgar1, Integer apgar5, Integer apgar10, boolean reanimation, boolean allaitementPrecoce,
                            boolean vitamineK, boolean vaccinsNaissance, String observations, Long patientId, String patient,
                            String numeroDossier) { }

    public record VueAccouchement(Long id, Instant survenuLe, int ageGestationnel, Mode mode, Presentation presentation,
                                  Integer dureeTravail, Delivrance delivrance, Integer perteSanguine, Perinee perinee, EtatMere etatMere,
                                  String complications, String accoucheur, Long sejourId, List<VueEnfant> enfants) { }

    public record VueCpon(Long id, LocalDate faiteLe, int joursApres, Integer tensionSystolique, Integer tensionDiastolique,
                          Double temperature, Boolean involutionNormale, Lochies lochies, Allaitement allaitement, String planification,
                          String etatEnfant, String observations, String auteur) { }

    public record Dossier(Long id, Long patientId, String patiente, String numeroDossier, Integer age, String telephone,
                          String groupeSanguin, Statut statut, LocalDate ddr, LocalDate termePrevu, LocalDate debut, int ageGestationnel,
                          int gestite, int parite, int enfantsVivants, int avortements, int cesariennes, List<String> risques,
                          String antecedents, LocalDate finLe, String motifInterruption, List<Alerte> alertes, List<VueCpn> consultations,
                          VueAccouchement accouchement, List<VueCpon> suites, List<Resume> autresGrossesses, Instant ouverteLe) { }

    public record FicheGrossesse(Long patientId, LocalDate ddr, LocalDate termePrevu, BigDecimal gestite, BigDecimal parite,
                                 BigDecimal enfantsVivants, BigDecimal avortements, BigDecimal cesariennes, List<Risque> risques,
                                 String antecedents) { }

    public record Interruption(LocalDate date, String motif) { }

    public record Motif(String motif) { }

    public record FicheCpn(LocalDate faiteLe, BigDecimal poids, BigDecimal tensionSystolique, BigDecimal tensionDiastolique,
                           BigDecimal hauteurUterine, BigDecimal bruitsCoeur, Boolean mouvementsActifs, Presentation presentation,
                           Boolean oedemes, Proteinurie proteinurie, BigDecimal hemoglobine, BigDecimal dosePaludisme,
                           BigDecimal doseTetanos, Boolean ferAcideFolique, Boolean moustiquaire, Boolean deparasitage, String examens,
                           String observations, LocalDate prochainRendezVous) { }

    public record FicheNouveauNe(Sexe sexe, Issue issue, BigDecimal poids, BigDecimal taille, BigDecimal perimetreCranien,
                                 BigDecimal apgar1, BigDecimal apgar5, BigDecimal apgar10, Boolean reanimation, Boolean allaitementPrecoce,
                                 Boolean vitamineK, Boolean vaccinsNaissance, String observations, Boolean creerDossier, String prenom) { }

    public record FicheAccouchement(Instant survenuLe, Mode mode, Presentation presentation, BigDecimal dureeTravail,
                                    Delivrance delivrance, BigDecimal perteSanguine, Perinee perinee, EtatMere etatMere,
                                    String complications, String accoucheur, Long sejourId, List<FicheNouveauNe> enfants) { }

    public record FicheCpon(LocalDate faiteLe, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal temperature,
                            Boolean involutionNormale, Lochies lochies, Allaitement allaitement, String planification, String etatEnfant,
                            String observations) { }
}
