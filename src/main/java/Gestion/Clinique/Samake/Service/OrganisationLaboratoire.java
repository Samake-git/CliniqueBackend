package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.Analyse;
import Gestion.Clinique.Samake.Model.Analyse.Etape;
import Gestion.Clinique.Samake.Model.Analyse.Priorite;
import Gestion.Clinique.Samake.Model.BilanLaboratoire;
import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Repository.AnalyseRepository.Suivi;
import Gestion.Clinique.Samake.Repository.AnalyseRepository;
import Gestion.Clinique.Samake.Repository.BilanLaboratoireRepository;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Organisation du laboratoire : bilans (plusieurs examens prescrits ensemble), priorité et délais de rendu,
 * prélèvement par tube avec code généré et étiquettes d’échantillon.
 */
@Service
@Transactional(readOnly = true)
public class OrganisationLaboratoire {
    static final int DELAI_MAX = 43_200;
    private static final List<Etape> ACTIVES = List.of(Etape.DEMANDEE, Etape.PRELEVEE, Etape.A_VALIDER);

    private final LaboratoireService labo;
    private final BilanLaboratoireRepository bilans;
    private final TypeAnalyseRepository types;
    private final AnalyseRepository analyses;
    private final CatalogueLaboratoire catalogue;

    public OrganisationLaboratoire(LaboratoireService labo, BilanLaboratoireRepository bilans, TypeAnalyseRepository types,
                                   AnalyseRepository analyses, CatalogueLaboratoire catalogue) {
        this.labo = labo;
        this.bilans = bilans;
        this.types = types;
        this.analyses = analyses;
        this.catalogue = catalogue;
    }

    // ------------------------------------------------------------------ Bilans

    public List<BilanVue> bilans() {
        Map<Integer, TypeAnalyse> parId = types.findAll().stream().collect(Collectors.toMap(TypeAnalyse::getId, Function.identity()));
        return bilans.findAllByOrderByNomAsc().stream().map(bilan -> vue(bilan, parId)).toList();
    }

    @Transactional
    public BilanVue creer(BilanSaisie saisie) {
        BilanLaboratoire bilan = new BilanLaboratoire();
        remplir(bilan, saisie);
        return vue(bilans.save(bilan), typesParId());
    }

    @Transactional
    public BilanVue modifier(long id, BilanSaisie saisie) {
        BilanLaboratoire bilan = bilans.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Bilan introuvable."));
        remplir(bilan, saisie);
        return vue(bilan, typesParId());
    }

    @Transactional
    public void supprimer(long id) {
        BilanLaboratoire bilan = bilans.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Bilan introuvable."));
        bilans.delete(bilan);
    }

    /** Bilans proposés par le catalogue Keneyaso, avec les examens déjà présents dans le catalogue de la structure. */
    public List<SuggestionBilan> suggestions() {
        Map<String, TypeAnalyse> importes = new HashMap<>();
        for (TypeAnalyse type : types.findAll()) if (type.getCodeCatalogue() != null) importes.putIfAbsent(type.getCodeCatalogue(), type);
        Set<String> dejaPresents = bilans.findAll().stream().map(BilanLaboratoire::getCodeCatalogue)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return catalogue.bilans().stream().map(bilan -> {
            List<String> examens = bilan.examens().stream().map(code -> catalogue.examen(code).orElseThrow().nom()).toList();
            List<String> manquants = bilan.examens().stream().filter(code -> !importes.containsKey(code))
                    .map(code -> catalogue.examen(code).orElseThrow().nom()).toList();
            List<String> codesManquants = bilan.examens().stream().filter(code -> !importes.containsKey(code)).toList();
            return new SuggestionBilan(bilan.code(), bilan.nom(), examens, manquants, codesManquants, dejaPresents.contains(bilan.code()));
        }).toList();
    }

    @Transactional
    public BilanVue importer(String code) {
        var modele = catalogue.bilan(code).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Bilan absent du catalogue de référence."));
        if (bilans.findAll().stream().anyMatch(b -> code.equals(b.getCodeCatalogue()))) {
            throw erreur(HttpStatus.CONFLICT, modele.nom() + " est déjà dans vos bilans.");
        }
        Map<String, TypeAnalyse> importes = new HashMap<>();
        for (TypeAnalyse type : types.findAll()) if (type.getCodeCatalogue() != null) importes.putIfAbsent(type.getCodeCatalogue(), type);
        List<String> manquants = modele.examens().stream().filter(c -> !importes.containsKey(c))
                .map(c -> catalogue.examen(c).orElseThrow().nom()).toList();
        if (!manquants.isEmpty()) {
            throw erreur(HttpStatus.CONFLICT, "Ajoutez d’abord ces examens depuis le catalogue de référence : " + String.join(", ", manquants) + ".");
        }
        BilanLaboratoire bilan = new BilanLaboratoire();
        remplir(bilan, new BilanSaisie(nomLibre(modele.nom()), modele.examens().stream().map(c -> importes.get(c).getId()).toList(), true));
        bilan.setCodeCatalogue(code);
        return vue(bilans.save(bilan), typesParId());
    }

    private String nomLibre(String nom) {
        return bilans.existsByNomIgnoreCase(nom) ? nom + " (catalogue)" : nom;
    }

    private void remplir(BilanLaboratoire bilan, BilanSaisie saisie) {
        if (saisie == null) throw erreur(HttpStatus.BAD_REQUEST, "Décrivez le bilan.");
        String nom = saisie.nom() == null ? "" : saisie.nom().strip();
        if (nom.length() < 2 || nom.length() > 120) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le nom du bilan (120 caractères au plus).");
        if (bilans.findAll().stream().anyMatch(b -> !Objects.equals(b.getId(), bilan.getId()) && b.getNom().equalsIgnoreCase(nom))) {
            throw erreur(HttpStatus.CONFLICT, "Un bilan porte déjà ce nom.");
        }
        List<Integer> ids = saisie.typeIds() == null ? List.of() : saisie.typeIds();
        if (ids.size() < 2 || ids.size() > 30 || ids.stream().anyMatch(Objects::isNull) || new HashSet<>(ids).size() != ids.size()) {
            throw erreur(HttpStatus.BAD_REQUEST, "Un bilan regroupe de 2 à 30 examens différents.");
        }
        Set<Integer> existants = types.findAllById(ids).stream().map(TypeAnalyse::getId).collect(Collectors.toSet());
        if (!existants.containsAll(ids)) throw erreur(HttpStatus.NOT_FOUND, "Un examen du bilan est introuvable.");
        bilan.setNom(nom);
        bilan.setActif(saisie.actif() == null || saisie.actif());
        bilan.getTypeIds().clear();
        bilan.getTypeIds().addAll(ids);
    }

    private Map<Integer, TypeAnalyse> typesParId() {
        return types.findAll().stream().collect(Collectors.toMap(TypeAnalyse::getId, Function.identity()));
    }

    private BilanVue vue(BilanLaboratoire bilan, Map<Integer, TypeAnalyse> parId) {
        List<ExamenBilan> examens = bilan.getTypeIds().stream().map(parId::get).filter(Objects::nonNull)
                .map(t -> new ExamenBilan(t.getId(), t.getNom(), Math.round((double) t.getPrix()), t.getEchantillon())).toList();
        long total = examens.stream().mapToLong(ExamenBilan::prix).sum();
        return new BilanVue(bilan.getId(), bilan.getNom(), bilan.getCodeCatalogue(), bilan.isActif(), examens, total);
    }

    // ------------------------------------------------------------------ Prescription groupée

    /**
     * Prescrit en une fois un bilan et/ou plusieurs examens. Un examen déjà en cours pour la même consultation
     * n’est pas prescrit une seconde fois.
     */
    @Transactional
    public Prescription prescrire(PrescriptionLot lot, Utilisateur auteur) {
        if (lot == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez les examens à prescrire.");
        LinkedHashMap<Integer, String> choix = new LinkedHashMap<>();
        if (lot.bilanId() != null) {
            BilanLaboratoire bilan = bilans.findById(lot.bilanId()).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Bilan introuvable."));
            if (!bilan.isActif()) throw erreur(HttpStatus.CONFLICT, "Ce bilan n’est plus proposé.");
            for (Integer id : bilan.getTypeIds()) choix.putIfAbsent(id, bilan.getNom());
        }
        for (Integer id : lot.typeIds() == null ? List.<Integer>of() : lot.typeIds()) {
            if (id == null) throw erreur(HttpStatus.BAD_REQUEST, "Examen invalide.");
            choix.putIfAbsent(id, null);
        }
        if (choix.isEmpty() || choix.size() > 40) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez de 1 à 40 examens.");
        Set<Integer> enCours = analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdAsc(lot.consultationId()).stream()
                .filter(a -> ACTIVES.contains(a.getEtape())).map(a -> a.getTypeAnalyse().getId()).collect(Collectors.toSet());
        Map<Integer, TypeAnalyse> parId = typesParId();
        List<LaboratoireService.Vue> creees = new ArrayList<>();
        List<String> ignorees = new ArrayList<>();
        for (var entree : choix.entrySet()) {
            TypeAnalyse type = parId.get(entree.getKey());
            if (type == null) throw erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable.");
            if (enCours.contains(type.getId())) {
                ignorees.add(type.getNom());
                continue;
            }
            creees.add(labo.demander(lot.consultationId(), type.getId(), lot.priorite(), lot.renseignements(), entree.getValue(), auteur));
        }
        return new Prescription(creees, ignorees);
    }

    // ------------------------------------------------------------------ Prélèvement par tube et étiquettes

    /**
     * Prélève ensemble les examens d’une même demande. Les examens qui utilisent le même type d’échantillon
     * partagent un tube, donc un code ; chaque tube reçoit une étiquette.
     */
    @Transactional
    public List<Etiquette> prelever(List<Integer> ids, Long auteurId) {
        if (ids != null && ids.size() <= 40) reserver(ids);
        List<Analyse> lot = chargerLot(ids);
        Integer consultation = null;
        for (Analyse analyse : lot) {
            if (analyse.getEtape() != Etape.DEMANDEE) {
                throw erreur(HttpStatus.CONFLICT, analyse.getTypeAnalyse().getNom() + " n’est plus à prélever. Actualisez la demande.");
            }
            if (consultation != null && !consultation.equals(analyse.getConsultation().getId())) {
                throw erreur(HttpStatus.BAD_REQUEST, "Prélevez ensemble les examens d’une même demande.");
            }
            consultation = analyse.getConsultation().getId();
        }
        Map<String, List<Analyse>> tubes = new LinkedHashMap<>();
        for (Analyse analyse : lot) {
            String echantillon = analyse.getTypeAnalyse().getEchantillon();
            String cle = echantillon == null || echantillon.isBlank() ? "#" + analyse.getId() : echantillon.strip().toLowerCase(Locale.FRENCH);
            tubes.computeIfAbsent(cle, c -> new ArrayList<>()).add(analyse);
        }
        for (List<Analyse> tube : tubes.values()) {
            String code = LaboratoireService.codeEchantillon(tube.get(0).getNumero());
            String echantillon = tube.get(0).getTypeAnalyse().getEchantillon();
            String nature = echantillon == null || echantillon.isBlank() ? "Échantillon" : echantillon.strip();
            for (Analyse analyse : tube) labo.prelever(analyse.getId(), code, nature, auteurId);
        }
        return etiquettes(lot.stream().map(Analyse::getId).toList());
    }

    /** Réception (ou refus) de tous les examens d’un tube, identifié par son code. */
    @Transactional
    public List<LaboratoireService.Vue> recevoir(String code, boolean accepte, String motif, Long auteurId) {
        if (code == null || code.isBlank()) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le code de l’échantillon.");
        reserver(analyses.idsDuTube(code.strip()));
        List<Analyse> tube = analyses.findByCodeEchantillonIgnoreCaseOrderByIdAsc(code.strip()).stream()
                .filter(a -> a.getEtape() == Etape.PRELEVEE && a.getRecuLe() == null).toList();
        if (tube.isEmpty()) throw erreur(HttpStatus.NOT_FOUND, "Aucun échantillon en attente de réception avec ce code.");
        return tube.stream().map(a -> labo.reception(a.getId(), accepte, motif, auteurId)).toList();
    }

    /** Scan d'un tube : les examens qu'il porte, pour ouvrir la bonne fiche sans recopier de nom ni de numéro. */
    public List<LaboratoireService.Vue> tube(String code) {
        if (code == null || code.isBlank()) throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le code de l’échantillon.");
        List<LaboratoireService.Vue> tube = analyses.findByCodeEchantillonIgnoreCaseOrderByIdAsc(code.strip()).stream()
                .filter(a -> a.getEtape() != Etape.ANNULEE).map(a -> labo.consulter(a.getId())).toList();
        if (tube.isEmpty()) throw erreur(HttpStatus.NOT_FOUND, "Aucun échantillon ne porte ce code. Vérifiez l’étiquette.");
        return tube;
    }

    public List<Etiquette> etiquettes(List<Integer> ids) {
        List<Analyse> lot = chargerLot(ids);
        Map<String, List<Analyse>> tubes = new LinkedHashMap<>();
        for (Analyse analyse : lot) {
            if (analyse.getCodeEchantillon() == null) continue;
            tubes.computeIfAbsent(analyse.getCodeEchantillon(), c -> new ArrayList<>()).add(analyse);
        }
        if (tubes.isEmpty()) throw erreur(HttpStatus.CONFLICT, "Ces examens n’ont pas encore d’échantillon identifié.");
        return tubes.entrySet().stream().map(entree -> {
            Analyse premier = entree.getValue().get(0);
            Patient patient = premier.getPatient();
            String nom = ((patient.getPrenom() == null ? "" : patient.getPrenom()) + " " + (patient.getNom() == null ? "" : patient.getNom())).strip();
            return new Etiquette(entree.getKey(), premier.getNatureEchantillon(), nom, patient.getNumeroDossier(),
                    sexe(patient.getSexe()), patient.getAgeActuel(), patient.getDateNaissance(),
                    entree.getValue().stream().map(a -> a.getTypeAnalyse().getNom()).toList(),
                    premier.getPreleveLe(), entree.getValue().stream().anyMatch(a -> a.getPriorite() == Priorite.URGENT),
                    premier.getConsultation().getId());
        }).toList();
    }

    /** Deux postes sur le même tube : le second attend, puis lit l'état laissé par le premier. Toujours dans le même ordre. */
    private void reserver(List<Integer> ids) {
        ids.stream().filter(Objects::nonNull).distinct().sorted().forEach(analyses::findForUpdateById);
    }

    private List<Analyse> chargerLot(List<Integer> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 40 || ids.stream().anyMatch(Objects::isNull)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez de 1 à 40 examens.");
        }
        List<Integer> distincts = ids.stream().distinct().toList();
        Map<Integer, Analyse> parId = analyses.findByIdIn(distincts).stream().filter(a -> a.getEtape() != null)
                .collect(Collectors.toMap(Analyse::getId, Function.identity()));
        if (parId.size() != distincts.size()) throw erreur(HttpStatus.NOT_FOUND, "Demande introuvable.");
        return distincts.stream().map(parId::get).toList();
    }

    private static String sexe(String valeur) {
        if (valeur == null) return null;
        String s = valeur.strip().toUpperCase(Locale.FRENCH);
        if (s.startsWith("F")) return "F";
        if (s.startsWith("M") || s.startsWith("H")) return "M";
        return null;
    }

    // ------------------------------------------------------------------ Délais de rendu

    @Transactional
    public TypeAnalyse modifierDelais(int typeId, Integer routine, Integer urgence) {
        if (routine == null || urgence == null || routine < 5 || urgence < 5 || routine > DELAI_MAX || urgence > DELAI_MAX) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez des délais entre 5 minutes et 30 jours.");
        }
        if (urgence > routine) throw erreur(HttpStatus.BAD_REQUEST, "Le délai en urgence ne peut pas dépasser le délai en routine.");
        TypeAnalyse type = types.findForUpdateById(typeId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        type.setDelaiRoutine(routine);
        type.setDelaiUrgence(urgence);
        return type;
    }

    /** Suivi des délais : examens en retard maintenant, et respect des délais sur les 30 derniers jours. */
    public TableauDelais delais(Utilisateur lecteur) {
        Instant maintenant = Instant.now();
        // Un simple demandeur (médecin, sage-femme) ne compte et ne voit que ses propres demandes.
        Long prescripteur = LaboratoireService.prescripteurSeul(lecteur);
        List<Suivi> actives = analyses.suivis(ACTIVES).stream().filter(a -> prescripteur == null || prescripteur.equals(a.prescripteur())).toList();
        List<Integer> enRetard = actives.stream().filter(a -> a.enRetard(maintenant)).sorted(Comparator.comparing(Suivi::echeance)).limit(50).map(Suivi::id).toList();
        List<LaboratoireService.Vue> retards = enRetard.isEmpty() ? List.of() : analyses.findByIdIn(enRetard).stream()
                .sorted(Comparator.comparing(Analyse::getEcheance)).map(LaboratoireService.Vue::new).toList();
        long urgentes = actives.stream().filter(a -> a.priorite() == Priorite.URGENT).count();
        long aPrelever = actives.stream().filter(a -> a.etape() == Etape.DEMANDEE).count();
        List<Suivi> validees = analyses.suivisValides(maintenant.minus(Duration.ofDays(30))).stream()
                .filter(a -> a.echeance() != null && (prescripteur == null || prescripteur.equals(a.prescripteur()))).toList();
        Map<Integer, List<Suivi>> parExamen = validees.stream().collect(Collectors.groupingBy(Suivi::typeId));
        List<DelaiExamen> examens = types.findAllById(parExamen.keySet()).stream().sorted(Comparator.comparing(TypeAnalyse::getNom)).map(type -> {
            List<Suivi> faits = parExamen.get(type.getId());
            return new DelaiExamen(type.getId(), type.getNom(), faits.size(), mediane(faits), pourcentage(faits),
                    LaboratoireService.delai(type, Priorite.ROUTINE), LaboratoireService.delai(type, Priorite.URGENT));
        }).toList();
        // Compteurs de la paillasse, dans l'ordre du travail : prélever, réceptionner, saisir, valider, imprimer.
        long aReceptionner = actives.stream().filter(a -> a.etape() == Etape.PRELEVEE && a.codeEchantillon() != null && a.recuLe() == null).count();
        long aSaisir = actives.stream().filter(a -> a.etape() == Etape.PRELEVEE && (a.recuLe() != null || a.codeEchantillon() == null)).count();
        long aValider = actives.stream().filter(a -> a.etape() == Etape.A_VALIDER).count();
        long aImprimer = labo.comptesRendusDuJour(null).stream().filter(c -> c.imprimeLe() == null && labo.consultationVisible(c.consultationId(), lecteur)).count();
        return new TableauDelais(actives.size(), aPrelever, urgentes, retards.size(), retards, validees.size(),
                pourcentage(validees), mediane(validees), examens, aReceptionner, aSaisir, aValider, aImprimer);
    }

    private static Integer pourcentage(List<Suivi> validees) {
        if (validees.isEmpty()) return null;
        long dans = validees.stream().filter(a -> !a.termineLe().isAfter(a.echeance())).count();
        return (int) Math.round(dans * 100.0 / validees.size());
    }

    /** Délai médian en minutes entre la réception (ou le prélèvement) et la validation. */
    private static Integer mediane(List<Suivi> validees) {
        List<Long> durees = validees.stream().map(a -> Duration.between(a.recuLe() != null ? a.recuLe() : a.preleveLe(), a.termineLe()).toMinutes()).sorted().toList();
        if (durees.isEmpty()) return null;
        int milieu = durees.size() / 2;
        return (int) (durees.size() % 2 == 1 ? durees.get(milieu) : (durees.get(milieu - 1) + durees.get(milieu)) / 2);
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    public record BilanSaisie(String nom, List<Integer> typeIds, Boolean actif) {}
    public record ExamenBilan(int typeId, String nom, long prix, String echantillon) {}
    public record BilanVue(Long id, String nom, String codeCatalogue, boolean actif, List<ExamenBilan> examens, long total) {}
    public record SuggestionBilan(String code, String nom, List<String> examens, List<String> manquants, List<String> codesManquants,
                                  boolean importe) {}
    public record PrescriptionLot(int consultationId, List<Integer> typeIds, Long bilanId, Priorite priorite, String renseignements) {}
    public record Prescription(List<LaboratoireService.Vue> creees, List<String> ignorees) {}
    public record Etiquette(String code, String nature, String patient, String numeroDossier, String sexe, Integer age,
                            LocalDate dateNaissance, List<String> examens, Instant preleveLe, boolean urgent, int consultationId) {}
    public record DelaiExamen(int typeId, String examen, int validees, Integer medianeMinutes, Integer pourcentageDansDelais,
                              int cibleRoutine, int cibleUrgence) {}
    public record TableauDelais(int enCours, long aPrelever, long urgentes, int enRetard, List<LaboratoireService.Vue> retards,
                                int valideesSur30Jours, Integer pourcentageDansDelais, Integer medianeMinutes,
                                List<DelaiExamen> examens, long aReceptionner, long aSaisir, long aValider, long aImprimer) {}
}
