package Gestion.Clinique.Samake.Soins;

import Gestion.Clinique.Samake.Hospitalisation.ActeSejour;
import Gestion.Clinique.Samake.Hospitalisation.HospitalisationService;
import Gestion.Clinique.Samake.Hospitalisation.Sejour;
import Gestion.Clinique.Samake.Hospitalisation.SejourRepository;
import Gestion.Clinique.Samake.Dossier.Allergie;
import Gestion.Clinique.Samake.Dossier.AllergieRepository;
import Gestion.Clinique.Samake.Model.LotPharmacie;
import Gestion.Clinique.Samake.Model.Medicament;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.LotPharmacieRepository;
import Gestion.Clinique.Samake.Repository.MedicamentRepository;
import Gestion.Clinique.Samake.Repository.TriageRepository;
import Gestion.Clinique.Samake.Service.FacturationService.Annulation;
import Gestion.Clinique.Samake.Soins.Administration.Statut;
import Gestion.Clinique.Samake.Soins.LigneTraitement.Provenance;
import Gestion.Clinique.Samake.Soins.LigneTraitement.Type;
import Gestion.Clinique.Samake.Soins.LigneTraitement.Voie;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Soins infirmiers des patients hospitalisés : plan de traitement prescrit, administrations tracées,
 * surveillance des constantes et transmissions entre équipes.
 */
@Service
@Transactional(readOnly = true)
public class SoinsService {
    static final ZoneId ZONE = ZoneId.of("Africa/Bamako");
    /** Une prise non faite une heure après l'horaire prévu est signalée en retard. */
    private static final Duration RETARD = Duration.ofHours(1);
    /** Une prise ne s'enregistre pas plus de deux heures avant l'horaire prévu. */
    private static final Duration AVANCE = Duration.ofHours(2);

    private final SejourRepository sejours;
    private final LigneTraitementRepository lignes;
    private final AdministrationRepository administrations;
    private final SortieStockSoinRepository sorties;
    private final ConstanteSoinRepository constantes;
    private final TransmissionRepository transmissions;
    private final MedicamentRepository medicaments;
    private final LotPharmacieRepository lots;
    private final HospitalisationService hospitalisation;
    private final TriageRepository triages;
    private final AllergieRepository allergies;

    public SoinsService(SejourRepository sejours, LigneTraitementRepository lignes, AdministrationRepository administrations,
                        SortieStockSoinRepository sorties, ConstanteSoinRepository constantes, TransmissionRepository transmissions,
                        MedicamentRepository medicaments, LotPharmacieRepository lots, HospitalisationService hospitalisation,
                        TriageRepository triages, AllergieRepository allergies) {
        this.triages = triages;
        this.allergies = allergies;
        this.sejours = sejours;
        this.lignes = lignes;
        this.administrations = administrations;
        this.sorties = sorties;
        this.constantes = constantes;
        this.transmissions = transmissions;
        this.medicaments = medicaments;
        this.lots = lots;
        this.hospitalisation = hospitalisation;
    }

    // ---------------------------------------------------------------- Lecture

    /** Tableau du service : chaque patient hospitalisé avec les prises du jour et sa dernière surveillance. */
    public List<LigneTableau> tableau(LocalDate jour) {
        LocalDate date = jour == null ? LocalDate.now(ZONE) : jour;
        List<Sejour> liste = sejours.enCours("", "%", PageRequest.of(0, 500)).getContent();
        if (liste.isEmpty()) return List.of();
        List<Long> ids = liste.stream().map(Sejour::getId).toList();
        Map<Long, List<LigneTraitement>> parSejour = lignes.desSejours(ids).stream()
                .collect(Collectors.groupingBy(l -> l.getSejour().getId()));
        List<Long> idsLignes = parSejour.values().stream().flatMap(List::stream).map(LigneTraitement::getId).toList();
        List<Administration> faites = idsLignes.isEmpty() ? List.of() : administrations.entre(idsLignes, debut(date), debut(date.plusDays(1)));
        Map<Long, ConstanteSoin> dernieres = constantes.derniers(ids).stream()
                .collect(Collectors.toMap(c -> c.getSejour().getId(), c -> c, (a, b) -> a.getId() > b.getId() ? a : b));
        Instant maintenant = Instant.now();
        List<LigneTableau> resultat = new ArrayList<>();
        for (Sejour sejour : liste) {
            List<LigneTraitement> plan = parSejour.getOrDefault(sejour.getId(), List.of());
            List<Prise> prises = planning(plan, faites, date, maintenant);
            ConstanteSoin derniere = dernieres.get(sejour.getId());
            resultat.add(new LigneTableau(sejour.getId(), sejour.getPatient().getId(), nom(sejour.getPatient()),
                    sejour.getLit().getChambre().getUnite().getNom(), sejour.getLit().getChambre().getNumero(), sejour.getLit().getNumero(),
                    sejour.getMotif(), (int) plan.stream().filter(l -> !l.arretee()).count(), prises,
                    derniere == null ? null : new VueConstante(derniere)));
        }
        return resultat;
    }

    /**
     * Feuille de température du séjour, remplie automatiquement : tous les relevés infirmiers du plus ancien au plus récent
     * et les traitements prescrits, sans recopie à la main.
     */
    public FeuilleTemperature feuilleTemperature(Long sejourId) {
        Sejour sejour = sejours.findById(sejourId).orElseThrow(SoinsService::sejourIntrouvable);
        Patient patient = sejour.getPatient();
        return new FeuilleTemperature(sejour.getId(), patient.getId(), nom(patient), patient.getNumeroDossier(),
                patient.getDateNaissance() == null ? null : patient.getDateNaissance().toString(), patient.getSexe(),
                sejour.getLit().getChambre().getUnite().getNom(), sejour.getLit().getChambre().getNumero(), sejour.getLit().getNumero(),
                sejour.getMotif(), sejour.getMedecinReferent(), sejour.getEntreeLe(), sejour.getSortieLe(),
                constantes.findBySejour_IdOrderByPriseLeAscIdAsc(sejour.getId()).stream().map(VueConstante::new).toList(),
                lignes.duSejour(sejour.getId()).stream().map(l -> new VueLigne(l, null)).toList(),
                patient.getNom(), patient.getPrenom(), patient.getAgeActuel(), patient.getAdresse(), patient.getProfession(), patient.getEthenie(),
                poids(patient), triages.findFirstByTicket_Patient_IdAndTailleIsNotNullOrderByDateSaisieDescIdDesc(patient.getId())
                        .map(t -> t.getTaille()).orElse(null),
                patient.getGroupeSanguin(), allergies.findByPatient_IdOrderByActiveDescIdDesc(patient.getId()).stream()
                        .filter(Allergie::isActive).map(Allergie::getAgent).collect(Collectors.joining(", ")));
    }

    /** Poids du dossier, sinon le dernier poids pesé au triage (en kg). */
    private String poids(Patient patient) {
        if (patient.getPoids() != null && !patient.getPoids().isBlank()) return patient.getPoids();
        return triages.findFirstByTicket_Patient_IdAndPoidsIsNotNullOrderByDateSaisieDescIdDesc(patient.getId())
                .map(t -> String.valueOf(t.getPoids()).replaceAll("\\.0$", "")).orElse(null);
    }

    public Fiche fiche(Long sejourId, LocalDate jour) {
        Sejour sejour = sejours.findById(sejourId).orElseThrow(SoinsService::sejourIntrouvable);
        return vue(sejour, jour == null ? LocalDate.now(ZONE) : jour);
    }

    /** Médicaments actifs du référentiel avec leur stock utilisable, pour prescrire un médicament fourni par la structure. */
    public List<MedicamentDisponible> medicaments(String recherche) {
        String terme = recherche == null ? "" : recherche.trim();
        List<Medicament> liste = medicaments.findByActifTrueAndNomContainingIgnoreCaseOrderByNomAscIdAsc(terme, PageRequest.of(0, 20)).getContent();
        if (liste.isEmpty()) return List.of();
        Map<String, Long> stock = new HashMap<>();
        for (Object[] ligne : lots.stockUtilisable(liste.stream().map(m -> m.getNom().toLowerCase(Locale.ROOT)).toList(), LocalDate.now(ZONE))) {
            stock.put((String) ligne[0], ((Number) ligne[1]).longValue());
        }
        return liste.stream().map(m -> new MedicamentDisponible(m.getId(), m.getNom(), m.getForme(), m.getDosage(), m.getPresentation(),
                m.getPrixVente(), stock.getOrDefault(m.getNom().toLowerCase(Locale.ROOT), 0L))).toList();
    }

    // ---------------------------------------------------------------- Plan de traitement

    @Transactional
    public Fiche prescrire(Long sejourId, FicheLigne fiche, Utilisateur auteur) {
        Sejour sejour = sejourEnCours(sejourId);
        if (fiche.type() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez médicament ou soin.");
        LocalDate aujourdhui = LocalDate.now(ZONE);
        LocalDate debut = fiche.debut() == null ? aujourdhui : fiche.debut();
        if (fiche.fin() != null && fiche.fin().isBefore(debut)) throw erreur(HttpStatus.BAD_REQUEST, "La fin du traitement précède son début.");
        String horaires = horaires(fiche.horaires());
        String instructions = optionnel(fiche.instructions(), 300);
        String prescripteur = optionnel(fiche.prescripteur(), 120);
        if (prescripteur == null) prescripteur = nom(auteur);
        LigneTraitement ligne;
        if (fiche.type() == Type.MEDICAMENT) {
            Provenance provenance = fiche.provenance();
            if (provenance == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez si le médicament est fourni par la structure ou apporté par le patient.");
            Medicament medicament = null;
            int quantite = 0;
            String libelle;
            if (provenance == Provenance.STRUCTURE) {
                if (fiche.medicamentId() == null) {
                    throw erreur(HttpStatus.BAD_REQUEST, "Choisissez le médicament dans le référentiel de la pharmacie.");
                }
                medicament = medicaments.findById(fiche.medicamentId()).filter(Medicament::isActif)
                        .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Médicament introuvable ou inactif."));
                quantite = fiche.quantiteParPrise() == null ? 1 : fiche.quantiteParPrise();
                if (quantite < 1 || quantite > 100) throw erreur(HttpStatus.BAD_REQUEST, "La quantité par prise doit être comprise entre 1 et 100 unités.");
                libelle = medicament.getNom();
            } else {
                libelle = texte(fiche.libelle(), 160, "Indiquez le nom du médicament.");
            }
            ligne = new LigneTraitement(sejour, Type.MEDICAMENT, libelle, medicament, provenance, optionnel(fiche.dose(), 60),
                    fiche.voie() == null ? Voie.ORALE : fiche.voie(), horaires, quantite, 0, debut, fiche.fin(), instructions,
                    prescripteur, auteur.getId());
        } else {
            long tarif = fiche.tarif() == null ? 0 : montant(fiche.tarif());
            ligne = new LigneTraitement(sejour, Type.SOIN, texte(fiche.libelle(), 160, "Indiquez le soin à réaliser."), null, null,
                    null, null, horaires, 0, tarif, debut, fiche.fin(), instructions, prescripteur, auteur.getId());
        }
        lignes.saveAndFlush(ligne);
        return vue(sejour, LocalDate.now(ZONE));
    }

    @Transactional
    public Fiche arreter(Long ligneId, String motif, Utilisateur auteur) {
        LigneTraitement ligne = lignes.findById(ligneId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ligne de traitement introuvable."));
        Sejour sejour = sejourEnCours(ligne.getSejour().getId());
        if (!ligne.arretee()) ligne.arreter(auteur.getId(), texte(motif, 300, "Indiquez le motif de l’arrêt."));
        return vue(sejour, LocalDate.now(ZONE));
    }

    // ---------------------------------------------------------------- Administrations

    @Transactional
    public Fiche administrer(Long ligneId, NouvelleAdministration demande, Utilisateur auteur) {
        LigneTraitement candidate = lignes.findById(ligneId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Ligne de traitement introuvable."));
        Sejour sejour = sejourEnCours(candidate.getSejour().getId());
        LigneTraitement ligne = lignes.findById(ligneId).orElseThrow();
        if (demande.reference() == null || demande.statut() == null) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez si le soin a été fait.");
        String reference = demande.reference().toString();
        Optional<Administration> precedente = administrations.findByReference(reference);
        if (precedente.isPresent()) {
            Administration a = precedente.get();
            if (!a.getLigne().getId().equals(ligneId) || a.getStatut() != demande.statut() || !Objects.equals(a.getPrevueLe(), demande.prevueLe())) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence a déjà servi pour un autre enregistrement.");
            }
            return vue(sejour, LocalDate.now(ZONE));
        }
        Instant maintenant = Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant();
        Instant prevue = demande.prevueLe();
        if (prevue != null) {
            verifierHoraire(ligne, prevue);
            if (prevue.minus(AVANCE).isAfter(maintenant)) {
                throw erreur(HttpStatus.CONFLICT, "Cette prise est prévue plus tard : elle s’enregistre au plus deux heures avant l’horaire.");
            }
            if (!administrations.actives(ligneId, prevue).isEmpty()) {
                throw erreur(HttpStatus.CONFLICT, "Cette prise a déjà été enregistrée par un collègue. Actualisez la fiche.");
            }
        } else {
            if (!ligne.siBesoin()) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez l’horaire de la prise.");
            if (ligne.arretee()) throw erreur(HttpStatus.CONFLICT, "Ce traitement est arrêté.");
            if (!ligne.couvre(LocalDate.now(ZONE))) throw erreur(HttpStatus.CONFLICT, "Ce traitement n’est pas en cours aujourd’hui.");
        }
        String commentaire = optionnel(demande.commentaire(), 300);
        if (demande.statut() != Statut.ADMINISTRE && commentaire == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez pourquoi le soin n’a pas été fait.");
        }
        boolean consomme = demande.statut() == Statut.ADMINISTRE && ligne.fourniParStructure();
        int quantite = consomme ? ligne.getQuantiteParPrise() : 0;
        Administration administration = administrations.save(new Administration(ligne, prevue, demande.statut(), quantite, commentaire,
                auteur.getId(), nom(auteur), reference));
        if (consomme) {
            Medicament medicament = ligne.getMedicament();
            destocker(administration, medicament, quantite);
            ActeSejour acte = hospitalisation.facturerSoin(sejour.getId(), "Médicament : " + libelleMedicament(ligne), quantite,
                    medicament.getPrixVente(), auteur.getId());
            administration.facturer(acte);
        } else if (demande.statut() == Statut.ADMINISTRE && ligne.getType() == Type.SOIN && ligne.getTarif() > 0) {
            administration.facturer(hospitalisation.facturerSoin(sejour.getId(), "Soin : " + ligne.getLibelle(), 1, ligne.getTarif(),
                    auteur.getId()));
        }
        administrations.flush();
        return vue(sejour, LocalDate.ofInstant(prevue == null ? maintenant : prevue, ZONE));
    }

    @Transactional
    public Fiche annuler(Long administrationId, String motif, Utilisateur auteur) {
        Administration candidate = administrations.findById(administrationId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Enregistrement introuvable."));
        Sejour sejour = sejourEnCours(candidate.getLigne().getSejour().getId());
        Administration administration = administrations.findById(administrationId).orElseThrow();
        LocalDate jour = LocalDate.ofInstant(administration.getPrevueLe() == null ? administration.getFaiteLe() : administration.getPrevueLe(), ZONE);
        if (administration.getAnnuleLe() != null) return vue(sejour, jour);
        String texte = texte(motif, 300, "Indiquez le motif de l’annulation.");
        if (administration.getActe() != null) {
            hospitalisation.annulerActe(sejour.getId(), administration.getActe().getId(), new Annulation(texte), auteur.getId());
        }
        for (SortieStockSoin sortie : sorties.findByAdministration_Id(administrationId)) {
            lots.findForUpdateById(sortie.getLot().getId()).orElseThrow().restaurer(sortie.getQuantite());
        }
        administration.annuler(auteur.getId(), texte);
        administrations.flush();
        return vue(sejour, jour);
    }

    // ---------------------------------------------------------------- Surveillance et transmissions

    @Transactional
    public Fiche releverConstantes(Long sejourId, FicheConstantes f, Utilisateur auteur) {
        Sejour sejour = sejourEnCours(sejourId);
        Double temperature = decimal(f.temperature(), 30, 45, "La température doit être comprise entre 30 et 45 °C.");
        Integer systolique = entier(f.tensionSystolique(), 40, 300, "La tension systolique doit être comprise entre 40 et 300 mmHg.");
        Integer diastolique = entier(f.tensionDiastolique(), 20, 200, "La tension diastolique doit être comprise entre 20 et 200 mmHg.");
        if ((systolique == null) != (diastolique == null)) throw erreur(HttpStatus.BAD_REQUEST, "Saisissez les deux chiffres de la tension.");
        if (systolique != null && diastolique >= systolique) throw erreur(HttpStatus.BAD_REQUEST, "La diastolique doit être inférieure à la systolique.");
        Integer pouls = entier(f.pouls(), 20, 250, "Le pouls doit être compris entre 20 et 250 battements par minute.");
        Integer frequence = entier(f.frequenceRespiratoire(), 4, 80, "La fréquence respiratoire doit être comprise entre 4 et 80 par minute.");
        Integer saturation = entier(f.saturation(), 50, 100, "La saturation doit être comprise entre 50 et 100 %.");
        Double glycemie = decimal(f.glycemie(), 0.2, 6, "La glycémie doit être comprise entre 0,2 et 6 g/L.");
        Integer diurese = entier(f.diurese(), 0, 10000, "La diurèse doit être comprise entre 0 et 10 000 mL.");
        Integer douleur = entier(f.douleur(), 0, 10, "La douleur se cote de 0 à 10.");
        if (Stream.of(temperature, systolique, pouls, frequence, saturation, glycemie, diurese, douleur).allMatch(Objects::isNull)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Saisissez au moins une mesure.");
        }
        constantes.saveAndFlush(new ConstanteSoin(sejour, temperature, systolique, diastolique, pouls, frequence, saturation, glycemie,
                diurese, douleur, optionnel(f.commentaire(), 300), auteur.getId(), nom(auteur)));
        return vue(sejour, LocalDate.now(ZONE));
    }

    @Transactional
    public Fiche transmettre(Long sejourId, FicheTransmission f, Utilisateur auteur) {
        Sejour sejour = sejourEnCours(sejourId);
        transmissions.saveAndFlush(new Transmission(sejour, f.categorie() == null ? Transmission.Categorie.OBSERVATION : f.categorie(),
                texte(f.texte(), 2000, "Écrivez la transmission."), auteur.getId(), nom(auteur)));
        return vue(sejour, LocalDate.now(ZONE));
    }

    // ---------------------------------------------------------------- Calculs

    private Fiche vue(Sejour sejour, LocalDate jour) {
        List<LigneTraitement> plan = lignes.duSejour(sejour.getId());
        List<Long> ids = plan.stream().map(LigneTraitement::getId).toList();
        List<Administration> du_jour = ids.isEmpty() ? List.of() : administrations.entre(ids, debut(jour), debut(jour.plusDays(1)));
        Map<String, Long> stock = new HashMap<>();
        List<String> noms = plan.stream().filter(l -> l.getMedicament() != null).map(l -> l.getMedicament().getNom().toLowerCase(Locale.ROOT))
                .distinct().toList();
        if (!noms.isEmpty()) {
            for (Object[] ligne : lots.stockUtilisable(noms, LocalDate.now(ZONE))) stock.put((String) ligne[0], ((Number) ligne[1]).longValue());
        }
        Patient patient = sejour.getPatient();
        List<Allergie> actives = allergies.findByPatient_IdOrderByActiveDescIdDesc(patient.getId()).stream().filter(Allergie::isActive).toList();
        return new Fiche(sejour.getId(), patient.getId(), nom(patient), patient.getNumeroDossier(),
                sejour.getLit().getChambre().getUnite().getNom(), sejour.getLit().getChambre().getNumero(), sejour.getLit().getNumero(),
                sejour.getMotif(), sejour.getMedecinReferent(), sejour.getEntreeLe(), sejour.enCours(), jour,
                plan.stream().map(l -> new VueLigne(l, l.getMedicament() == null ? null
                        : stock.getOrDefault(l.getMedicament().getNom().toLowerCase(Locale.ROOT), 0L))).toList(),
                planning(plan, du_jour, jour, Instant.now()),
                du_jour.stream().map(VueAdministration::new).toList(),
                constantes.findBySejour_IdOrderByPriseLeDescIdDesc(sejour.getId(), PageRequest.of(0, 40)).stream().map(VueConstante::new).toList(),
                transmissions.findBySejour_IdOrderByCreeLeDescIdDesc(sejour.getId(), PageRequest.of(0, 50)).stream().map(VueTransmission::new).toList(),
                actives.stream().map(a -> a.getAgent() + (a.getReaction() == null || a.getReaction().isBlank() ? "" : " (" + a.getReaction() + ")")).toList(),
                actives.stream().filter(a -> a.getCategorie() == Allergie.Categorie.MEDICAMENT || a.getCategorie() == Allergie.Categorie.AUTRE)
                        .map(Allergie::getAgent).toList());
    }

    /** Prises du jour : chaque horaire des lignes en cours, plus les prises « si besoin » effectuées ce jour-là. */
    private static List<Prise> planning(List<LigneTraitement> plan, List<Administration> faites, LocalDate jour, Instant maintenant) {
        Map<Long, List<Administration>> parLigne = faites.stream().filter(a -> a.getAnnuleLe() == null)
                .collect(Collectors.groupingBy(a -> a.getLigne().getId()));
        List<Prise> prises = new ArrayList<>();
        for (LigneTraitement ligne : plan) {
            List<Administration> enregistrees = parLigne.getOrDefault(ligne.getId(), List.of());
            if (ligne.siBesoin()) {
                for (Administration a : enregistrees) prises.add(new Prise(ligne, a.getFaiteLe(), true, a, maintenant));
                continue;
            }
            if (!ligne.couvre(jour)) continue;
            for (LocalTime horaire : ligne.listeHoraires()) {
                Instant prevue = jour.atTime(horaire).atZone(ZONE).toInstant();
                Administration faite = enregistrees.stream().filter(a -> prevue.equals(a.getPrevueLe())).findFirst().orElse(null);
                if (faite == null && !ligne.due(prevue)) continue;
                prises.add(new Prise(ligne, prevue, false, faite, maintenant));
            }
        }
        prises.sort(Comparator.comparing(Prise::heure).thenComparing(Prise::ligneId));
        return prises;
    }

    private static void verifierHoraire(LigneTraitement ligne, Instant prevue) {
        ZonedDateTime moment = prevue.atZone(ZONE);
        if (ligne.siBesoin() || !ligne.listeHoraires().contains(moment.toLocalTime()) || !ligne.couvre(moment.toLocalDate())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Cet horaire ne figure pas dans le plan de soins.");
        }
        if (!ligne.due(prevue)) throw erreur(HttpStatus.CONFLICT, "Ce traitement était déjà arrêté à cet horaire.");
    }

    /** Prélève les unités sur les lots non périmés, en commençant par ceux qui périment le plus tôt. */
    private void destocker(Administration administration, Medicament medicament, int quantite) {
        List<LotPharmacie> candidats = lots.findByProduitIgnoreCaseAndDisponibleGreaterThanAndPeremptionGreaterThanEqualOrderByPeremptionAscIdAsc(
                medicament.getNom(), 0, LocalDate.now(ZONE), PageRequest.of(0, 50)).getContent();
        int reste = quantite;
        List<SortieStockSoin> prelevements = new ArrayList<>();
        for (LotPharmacie candidat : candidats) {
            if (reste == 0) break;
            LotPharmacie lot = lots.findForUpdateById(candidat.getId()).orElseThrow();
            int pris = Math.min(reste, lot.getDisponible());
            if (pris <= 0) continue;
            lot.retirer(pris);
            prelevements.add(new SortieStockSoin(administration, lot, pris));
            reste -= pris;
        }
        if (reste > 0) {
            throw erreur(HttpStatus.CONFLICT, "Stock insuffisant pour " + medicament.getNom() + " : " + (quantite - reste)
                    + " unité(s) utilisable(s). Réceptionnez un lot ou notez que le médicament est apporté par le patient.");
        }
        sorties.saveAll(prelevements);
    }

    private Sejour sejourEnCours(Long id) {
        Sejour sejour = sejours.verrouiller(id).orElseThrow(SoinsService::sejourIntrouvable);
        if (!sejour.enCours()) throw erreur(HttpStatus.CONFLICT, "Ce séjour est clôturé : le dossier de soins est en lecture seule.");
        return sejour;
    }

    private static Instant debut(LocalDate jour) { return jour.atStartOfDay(ZONE).toInstant(); }

    static String libelleMedicament(LigneTraitement ligne) {
        Medicament m = ligne.getMedicament();
        if (m == null) return ligne.getLibelle();
        return Stream.of(m.getNom(), m.getDosage()).filter(s -> s != null && !s.isBlank()).collect(Collectors.joining(" "));
    }

    private static String horaires(List<String> valeurs) {
        if (valeurs == null || valeurs.isEmpty()) return null;
        TreeSet<LocalTime> liste = new TreeSet<>();
        for (String valeur : valeurs) {
            try {
                LocalTime heure = LocalTime.parse(valeur.trim());
                if (heure.getSecond() != 0 || heure.getNano() != 0) throw new DateTimeParseException("", valeur, 0);
                liste.add(heure);
            } catch (DateTimeParseException | NullPointerException e) {
                throw erreur(HttpStatus.BAD_REQUEST, "Horaire invalide : utilisez le format HH:mm.");
            }
        }
        if (liste.size() > 12) throw erreur(HttpStatus.BAD_REQUEST, "Douze horaires au maximum par jour.");
        return liste.stream().map(LocalTime::toString).collect(Collectors.joining(","));
    }

    private static long montant(BigDecimal valeur) {
        try {
            long montant = valeur.longValueExact();
            if (montant < 0 || montant > 100_000_000) throw new ArithmeticException();
            return montant;
        } catch (ArithmeticException e) {
            throw erreur(HttpStatus.BAD_REQUEST, "Le tarif doit être un montant entier en FCFA.");
        }
    }

    private static Integer entier(BigDecimal valeur, int min, int max, String message) {
        if (valeur == null) return null;
        try {
            int nombre = valeur.intValueExact();
            if (nombre < min || nombre > max) throw new ArithmeticException();
            return nombre;
        } catch (ArithmeticException e) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static Double decimal(BigDecimal valeur, double min, double max, String message) {
        if (valeur == null) return null;
        double nombre = valeur.setScale(2, java.math.RoundingMode.HALF_UP).doubleValue();
        if (nombre < min || nombre > max) throw erreur(HttpStatus.BAD_REQUEST, message);
        return nombre;
    }

    private static String texte(String valeur, int maximum, String message) {
        String texte = optionnel(valeur, maximum);
        if (texte == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        return texte;
    }

    private static String optionnel(String valeur, int maximum) {
        if (valeur == null || valeur.isBlank()) return null;
        String texte = valeur.trim();
        if (texte.length() > maximum) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long : " + maximum + " caractères au maximum.");
        return texte;
    }

    private static String nom(Patient patient) {
        return Stream.of(patient.getPrenom(), patient.getNom()).filter(Objects::nonNull).collect(Collectors.joining(" ")).trim();
    }

    private static String nom(Utilisateur utilisateur) {
        String nom = Stream.of(utilisateur.getPrenom(), utilisateur.getNom()).filter(Objects::nonNull).collect(Collectors.joining(" ")).trim();
        return nom.length() > 120 ? nom.substring(0, 120) : nom;
    }

    private static ResponseStatusException sejourIntrouvable() { return erreur(HttpStatus.NOT_FOUND, "Séjour introuvable."); }

    private static ResponseStatusException erreur(HttpStatus code, String message) { return new ResponseStatusException(code, message); }

    // ---------------------------------------------------------------- Échanges

    public record FicheLigne(Type type, Long medicamentId, String libelle, Provenance provenance, String dose, Voie voie,
                             List<String> horaires, Integer quantiteParPrise, BigDecimal tarif, LocalDate debut, LocalDate fin,
                             String instructions, String prescripteur) {}
    public record NouvelleAdministration(Instant prevueLe, Statut statut, String commentaire, UUID reference) {}
    public record Motif(String motif) {}
    public record FicheConstantes(BigDecimal temperature, BigDecimal tensionSystolique, BigDecimal tensionDiastolique, BigDecimal pouls,
                                  BigDecimal frequenceRespiratoire, BigDecimal saturation, BigDecimal glycemie, BigDecimal diurese,
                                  BigDecimal douleur, String commentaire) {}
    public record FicheTransmission(Transmission.Categorie categorie, String texte) {}

    public record MedicamentDisponible(Long id, String nom, String forme, String dosage, String presentation, long prixVente, long stock) {}

    public record Prise(Long ligneId, Type type, String libelle, String detail, Provenance provenance, Instant heure, boolean siBesoin,
                        String etat, Long administrationId, Instant faiteLe, String auteur, String commentaire) {
        Prise(LigneTraitement l, Instant heure, boolean siBesoin, Administration a, Instant maintenant) {
            this(l.getId(), l.getType(), libelleMedicament(l), SoinsService.detail(l), l.getProvenance(), heure, siBesoin,
                    a != null ? a.getStatut().name() : maintenant.isAfter(heure.plus(RETARD)) ? "EN_RETARD" : "A_FAIRE",
                    a == null ? null : a.getId(), a == null ? null : a.getFaiteLe(), a == null ? null : a.getAuteurNom(),
                    a == null ? null : a.getCommentaire());
        }
    }

    static String detail(LigneTraitement l) {
        List<String> parties = new ArrayList<>();
        if (l.getDose() != null) parties.add(l.getDose());
        if (l.getVoie() != null) parties.add(l.getVoie().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        if (l.fourniParStructure()) parties.add(l.getQuantiteParPrise() + " unité(s) par prise");
        return String.join(" · ", parties);
    }

    public record VueLigne(Long id, Type type, String libelle, Long medicamentId, Provenance provenance, String dose, Voie voie,
                           List<String> horaires, boolean siBesoin, int quantiteParPrise, long prixUnitaire, long tarif, LocalDate debut,
                           LocalDate fin, String instructions, String prescripteur, Instant creeLe, Instant arreteLe, String motifArret,
                           Long stock) {
        VueLigne(LigneTraitement l, Long stock) {
            this(l.getId(), l.getType(), libelleMedicament(l), l.getMedicament() == null ? null : l.getMedicament().getId(), l.getProvenance(),
                    l.getDose(), l.getVoie(), l.listeHoraires().stream().map(LocalTime::toString).toList(), l.siBesoin(),
                    l.getQuantiteParPrise(), l.getMedicament() == null ? 0 : l.getMedicament().getPrixVente(), l.getTarif(), l.getDebut(),
                    l.getFin(), l.getInstructions(), l.getPrescripteur(), l.getCreeLe(), l.getArreteLe(), l.getMotifArret(), stock);
        }
    }

    public record VueAdministration(Long id, Long ligneId, String libelle, Instant prevueLe, Instant faiteLe, Statut statut, int quantite,
                                    String commentaire, String auteur, boolean facture, Instant annuleLe, String motifAnnulation) {
        VueAdministration(Administration a) {
            this(a.getId(), a.getLigne().getId(), libelleMedicament(a.getLigne()), a.getPrevueLe(), a.getFaiteLe(), a.getStatut(),
                    a.getQuantite(), a.getCommentaire(), a.getAuteurNom(), a.getActe() != null, a.getAnnuleLe(), a.getMotifAnnulation());
        }
    }

    public record VueConstante(Long id, Instant priseLe, Double temperature, Integer tensionSystolique, Integer tensionDiastolique,
                               Integer pouls, Integer frequenceRespiratoire, Integer saturation, Double glycemie, Integer diurese,
                               Integer douleur, String commentaire, String auteur) {
        VueConstante(ConstanteSoin c) {
            this(c.getId(), c.getPriseLe(), c.getTemperature(), c.getTensionSystolique(), c.getTensionDiastolique(), c.getPouls(),
                    c.getFrequenceRespiratoire(), c.getSaturation(), c.getGlycemie(), c.getDiurese(), c.getDouleur(), c.getCommentaire(),
                    c.getAuteurNom());
        }
    }

    public record VueTransmission(Long id, Transmission.Categorie categorie, String texte, Instant creeLe, String auteur) {
        VueTransmission(Transmission t) { this(t.getId(), t.getCategorie(), t.getTexte(), t.getCreeLe(), t.getAuteurNom()); }
    }

    public record LigneTableau(Long sejourId, Long patientId, String patient, String unite, String chambre, String lit, String motif,
                               int traitementsActifs, List<Prise> prises, VueConstante derniereConstante) {}

    public record FeuilleTemperature(Long sejourId, Long patientId, String patient, String numeroDossier, String dateNaissance,
                                     String sexe, String unite, String chambre, String lit, String motif, String medecinReferent,
                                     Instant entreeLe, Instant sortieLe, List<VueConstante> constantes, List<VueLigne> lignes,
                                     String nom, String prenom, Integer age, String adresse, String profession, String ethnie,
                                     String poids, Integer taille, String groupeSanguin, String allergies) {}

    public record Fiche(Long sejourId, Long patientId, String patient, String numeroDossier, String unite, String chambre, String lit,
                        String motif, String medecinReferent, Instant entreeLe, boolean enCours, LocalDate jour, List<VueLigne> lignes,
                        List<Prise> planning, List<VueAdministration> administrations, List<VueConstante> constantes,
                        List<VueTransmission> transmissions, List<String> allergies, List<String> allergiesMedicamenteuses) {}
}
