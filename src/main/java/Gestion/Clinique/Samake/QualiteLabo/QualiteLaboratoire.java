package Gestion.Clinique.Samake.QualiteLabo;

import Gestion.Clinique.Samake.Model.ReferenceLaboratoire;
import Gestion.Clinique.Samake.Model.TypeAnalyse;
import Gestion.Clinique.Samake.QualiteLabo.Appareil.Statut;
import Gestion.Clinique.Samake.QualiteLabo.InterventionAppareil.Nature;
import Gestion.Clinique.Samake.Repository.TypeAnalyseRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Contrôle interne de qualité et parc d’appareils du laboratoire : matériels de contrôle par appareil et paramètre,
 * règles de Westgard, graphique de Levey-Jennings, maintenances, pannes et étalonnages. Un résultat patient ne peut pas
 * être saisi sur un appareil arrêté, ni saisi ou validé tant que le contrôle de cet appareil est rejeté ou doit être repassé.
 */
@Service
@Transactional(readOnly = true)
public class QualiteLaboratoire {
    static final ZoneId BAMAKO = ZoneId.of("Africa/Bamako");
    private static final BigDecimal LIMITE = new BigDecimal("1000000000");

    /** Du plus favorable au plus défavorable : l’état d’un ensemble de contrôles est le plus défavorable. */
    public enum EtatControle { SANS_CONTROLE, CONFORME, ALERTE, A_FAIRE, A_REFAIRE, REJETE }

    private final AppareilRepository appareils;
    private final InterventionAppareilRepository interventions;
    private final MaterielControleRepository materiels;
    private final MesureControleRepository mesures;
    private final TypeAnalyseRepository types;

    public QualiteLaboratoire(AppareilRepository appareils, InterventionAppareilRepository interventions,
                              MaterielControleRepository materiels, MesureControleRepository mesures, TypeAnalyseRepository types) {
        this.appareils = appareils;
        this.interventions = interventions;
        this.materiels = materiels;
        this.mesures = mesures;
        this.types = types;
    }

    // ------------------------------------------------------------------ Appareils

    public List<AppareilVue> appareils() {
        Map<Integer, TypeAnalyse> parId = typesParId();
        Map<Long, List<MaterielControle>> parAppareil = materiels.findAllByOrderByIdAsc().stream().filter(MaterielControle::isActif)
                .collect(Collectors.groupingBy(m -> m.getAppareil().getId()));
        return appareils.findAllByOrderByNomAsc().stream()
                .map(a -> vue(a, parId, parAppareil.getOrDefault(a.getId(), List.of()))).toList();
    }

    @Transactional
    public AppareilVue creerAppareil(AppareilSaisie saisie) {
        Appareil appareil = new Appareil();
        remplir(appareil, saisie);
        appareils.save(appareil);
        return vue(appareil, typesParId(), List.of());
    }

    @Transactional
    public AppareilVue modifierAppareil(long id, AppareilSaisie saisie) {
        Appareil appareil = appareil(id);
        remplir(appareil, saisie);
        List<MaterielControle> actifs = materielsActifs(appareil);
        for (MaterielControle materiel : actifs) {
            if (!appareil.getTypeIds().contains(materiel.getTypeAnalyse().getId())) {
                throw erreur(HttpStatus.CONFLICT, "« " + materiel.getTypeAnalyse().getNom()
                        + " » a des contrôles actifs sur cet appareil : désactivez-les avant de retirer l’examen.");
            }
        }
        return vue(appareil, typesParId(), actifs);
    }

    private void remplir(Appareil appareil, AppareilSaisie saisie) {
        if (saisie == null) throw erreur(HttpStatus.BAD_REQUEST, "Appareil invalide.");
        String nom = texte(saisie.nom(), 120, "Indiquez le nom de l’appareil.");
        if (nom.length() < 2) throw erreur(HttpStatus.BAD_REQUEST, "Le nom de l’appareil est trop court.");
        boolean doublon = appareil.getId() == null ? appareils.existsByNomIgnoreCase(nom)
                : appareils.existsByNomIgnoreCaseAndIdNot(nom, appareil.getId());
        if (doublon) throw erreur(HttpStatus.CONFLICT, "Un appareil porte déjà ce nom.");
        if (saisie.miseEnService() != null && saisie.miseEnService().isAfter(aujourdhui())) {
            throw erreur(HttpStatus.BAD_REQUEST, "La date de mise en service ne peut pas être dans le futur.");
        }
        List<Integer> ids = saisie.typeIds() == null ? List.of() : saisie.typeIds().stream().filter(Objects::nonNull).distinct().toList();
        if (ids.size() > 200) throw erreur(HttpStatus.BAD_REQUEST, "Trop d’examens pour un seul appareil.");
        if (!typesParId().keySet().containsAll(ids)) throw erreur(HttpStatus.BAD_REQUEST, "Un des examens n’existe pas dans le catalogue.");
        appareil.setNom(nom);
        appareil.setFabricant(facultatif(saisie.fabricant(), 80));
        appareil.setModele(facultatif(saisie.modele(), 80));
        appareil.setNumeroSerie(facultatif(saisie.numeroSerie(), 80));
        appareil.setSection(facultatif(saisie.section(), 60));
        appareil.setMiseEnService(saisie.miseEnService());
        appareil.setFrequenceMaintenance(frequence(saisie.frequenceMaintenance()));
        appareil.setFrequenceEtalonnage(frequence(saisie.frequenceEtalonnage()));
        appareil.setNotes(facultatif(saisie.notes(), 500));
        appareil.getTypeIds().clear();
        appareil.getTypeIds().addAll(ids);
    }

    private Integer frequence(Integer jours) {
        if (jours == null) return null;
        if (jours < 1 || jours > 3650) throw erreur(HttpStatus.BAD_REQUEST, "La périodicité doit être comprise entre 1 et 3650 jours.");
        return jours;
    }

    public List<InterventionVue> interventions(long appareilId) {
        appareil(appareilId);
        return interventions.findTop50ByAppareil_IdOrderByEffectueLeDescIdDesc(appareilId).stream().map(InterventionVue::new).toList();
    }

    /** Enregistre une intervention et en tire l’état de l’appareil (panne, remise en service…) et les dates de maintenance. */
    @Transactional
    public AppareilVue intervenir(long appareilId, InterventionSaisie saisie, Long auteur) {
        Appareil appareil = appareil(appareilId);
        if (saisie == null || saisie.nature() == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la nature de l’intervention.");
        LocalDate date = saisie.date() == null ? aujourdhui() : saisie.date();
        if (date.isAfter(aujourdhui())) throw erreur(HttpStatus.BAD_REQUEST, "La date de l’intervention ne peut pas être dans le futur.");
        String description = texte(saisie.description(), 500, "Décrivez l’intervention.");
        if (description.length() < 3) throw erreur(HttpStatus.BAD_REQUEST, "Décrivez l’intervention.");
        Nature nature = saisie.nature();
        if (appareil.getStatut() == Statut.HORS_SERVICE && nature != Nature.REMISE_EN_SERVICE) {
            throw erreur(HttpStatus.CONFLICT, "Cet appareil est hors service : remettez-le en service d’abord.");
        }
        switch (nature) {
            case PANNE -> appareil.setStatut(Statut.EN_PANNE);
            case MISE_HORS_SERVICE -> appareil.setStatut(Statut.HORS_SERVICE);
            case REPARATION, REMISE_EN_SERVICE -> {
                appareil.setStatut(Statut.EN_SERVICE);
                appareil.setControleExigeDepuis(Instant.now());
            }
            case MAINTENANCE -> {
                if (appareil.getDerniereMaintenance() == null || date.isAfter(appareil.getDerniereMaintenance())) {
                    appareil.setDerniereMaintenance(date);
                }
            }
            case ETALONNAGE -> {
                if (appareil.getDernierEtalonnage() == null || date.isAfter(appareil.getDernierEtalonnage())) {
                    appareil.setDernierEtalonnage(date);
                }
                appareil.setControleExigeDepuis(Instant.now());
            }
        }
        InterventionAppareil intervention = new InterventionAppareil();
        intervention.setAppareil(appareil);
        intervention.setNature(nature);
        intervention.setEffectueLe(date);
        intervention.setDescription(description);
        intervention.setIntervenant(facultatif(saisie.intervenant(), 120));
        intervention.setEnregistreLe(Instant.now());
        intervention.setAuteur(auteur);
        interventions.save(intervention);
        return vue(appareil, typesParId(), materielsActifs(appareil));
    }

    // ------------------------------------------------------------------ Matériels de contrôle

    public List<MaterielVue> controles() {
        return materiels.findAllByOrderByIdAsc().stream().map(this::vue).toList();
    }

    @Transactional
    public MaterielVue creerControle(MaterielSaisie saisie) {
        MaterielControle materiel = new MaterielControle();
        remplir(materiel, saisie);
        materiels.save(materiel);
        return vue(materiel);
    }

    @Transactional
    public MaterielVue modifierControle(long id, MaterielSaisie saisie) {
        MaterielControle materiel = materiel(id);
        if (saisie != null && mesures.existsByMateriel_Id(id) && changeLaSerie(materiel, saisie)) {
            throw erreur(HttpStatus.CONFLICT, "Ce contrôle a déjà des passages : créez un nouveau lot plutôt que de changer "
                    + "l’appareil, l’examen, le paramètre, le niveau, le lot, la cible ou l’écart-type.");
        }
        remplir(materiel, saisie);
        return vue(materiel);
    }

    private boolean changeLaSerie(MaterielControle m, MaterielSaisie s) {
        return !Objects.equals(m.getAppareil().getId(), s.appareilId()) || s.typeId() == null || m.getTypeAnalyse().getId() != s.typeId()
                || !m.getParametre().equalsIgnoreCase(Objects.toString(s.parametre(), "").strip())
                || !m.getNiveau().equals(Objects.toString(s.niveau(), "").strip())
                || !m.getLot().equals(Objects.toString(s.lot(), "").strip())
                || s.cible() == null || m.getCible().compareTo(s.cible()) != 0
                || s.ecartType() == null || m.getEcartType().compareTo(s.ecartType()) != 0;
    }

    private void remplir(MaterielControle materiel, MaterielSaisie saisie) {
        if (saisie == null || saisie.appareilId() == null || saisie.typeId() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez l’appareil et l’examen contrôlés.");
        }
        Appareil appareil = appareil(saisie.appareilId());
        TypeAnalyse type = types.findById(saisie.typeId()).orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Examen introuvable."));
        if (!appareil.getTypeIds().contains(type.getId())) {
            throw erreur(HttpStatus.BAD_REQUEST, "Ajoutez « " + type.getNom() + " » aux examens réalisés par cet appareil.");
        }
        String parametre = texte(saisie.parametre(), 100, "Indiquez le paramètre contrôlé.");
        String code = null;
        String unite = facultatif(saisie.unite(), 30);
        if (!type.getReferences().isEmpty()) {
            ReferenceLaboratoire reference = type.getReferences().stream()
                    .filter(r -> r.typeReference() != ReferenceLaboratoire.TypeReference.QUALITATIVE && r.calcul() == null)
                    .filter(r -> r.parametre().equalsIgnoreCase(parametre)).findFirst()
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "« " + parametre + " » n’est pas un paramètre mesuré de « " + type.getNom() + " »."));
            materiel.setParametre(reference.parametre());
            code = reference.code();
            if (reference.unite() != null) unite = reference.unite();
        } else {
            materiel.setParametre(parametre);
        }
        String niveau = texte(saisie.niveau(), 40, "Indiquez le niveau du contrôle (par exemple Normal ou Pathologique).");
        String lot = texte(saisie.lot(), 40, "Indiquez le numéro de lot du contrôle.");
        BigDecimal cible = nombre(saisie.cible(), "Indiquez la valeur cible du lot.");
        BigDecimal ecartType = nombre(saisie.ecartType(), "Indiquez l’écart-type du lot.");
        if (ecartType.signum() <= 0) throw erreur(HttpStatus.BAD_REQUEST, "L’écart-type doit être supérieur à zéro.");
        boolean actif = saisie.actif() == null || saisie.actif();
        if (actif) {
            String nomParametre = materiel.getParametre();
            boolean doublon = materiels.findByAppareil_IdAndTypeAnalyse_IdAndActifTrue(appareil.getId(), type.getId()).stream()
                    .anyMatch(m -> !Objects.equals(m.getId(), materiel.getId()) && m.getParametre().equalsIgnoreCase(nomParametre)
                            && m.getNiveau().equalsIgnoreCase(niveau) && m.getLot().equalsIgnoreCase(lot));
            if (doublon) throw erreur(HttpStatus.CONFLICT, "Ce lot et ce niveau sont déjà suivis sur cet appareil pour ce paramètre.");
        }
        materiel.setAppareil(appareil);
        materiel.setTypeAnalyse(type);
        materiel.setCodeParametre(code);
        materiel.setUnite(unite);
        materiel.setNiveau(niveau);
        materiel.setLot(lot);
        materiel.setFabricant(facultatif(saisie.fabricant(), 80));
        materiel.setPeremption(saisie.peremption());
        materiel.setCible(cible);
        materiel.setEcartType(ecartType);
        materiel.setActif(actif);
    }

    /** Passe un contrôle : calcule l’écart réduit et applique les règles de Westgard sur la série du matériel. */
    @Transactional
    public MesureVue mesurer(long materielId, MesureSaisie saisie, Long auteur) {
        MaterielControle materiel = materiel(materielId);
        if (!materiel.isActif()) throw erreur(HttpStatus.CONFLICT, "Ce contrôle n’est plus actif.");
        if (materiel.getAppareil().getStatut() == Statut.HORS_SERVICE) throw erreur(HttpStatus.CONFLICT, "Cet appareil est hors service.");
        if (materiel.getPeremption() != null && materiel.getPeremption().isBefore(aujourdhui())) {
            throw erreur(HttpStatus.CONFLICT, "Ce lot de contrôle est périmé : passez un nouveau lot.");
        }
        BigDecimal valeur = nombre(saisie == null ? null : saisie.valeur(), "Saisissez la valeur obtenue.");
        BigDecimal z = valeur.subtract(materiel.getCible()).divide(materiel.getEcartType(), 3, RoundingMode.HALF_UP);
        if (z.abs().compareTo(new BigDecimal("99999")) > 0) {
            throw erreur(HttpStatus.BAD_REQUEST, "Valeur très éloignée de la cible : vérifiez l’unité et la saisie.");
        }
        List<MesureControle> precedents = new ArrayList<>(
                mesures.findTop9ByMateriel_IdAndStatutNotOrderByMesureLeDescIdDesc(materielId, MesureControle.Statut.REJETE));
        Collections.reverse(precedents);
        Westgard.Evaluation evaluation = Westgard.evaluer(z.doubleValue(), precedents.stream().map(m -> m.getZ().doubleValue()).toList());
        MesureControle mesure = new MesureControle();
        mesure.setMateriel(materiel);
        mesure.setValeur(valeur);
        mesure.setZ(z);
        mesure.setStatut(evaluation.statut());
        mesure.setRegles(evaluation.regles().isEmpty() ? null : String.join(", ", evaluation.regles()));
        mesure.setMesureLe(Instant.now());
        mesure.setAuteur(auteur);
        mesure.setCommentaire(facultatif(saisie.commentaire(), 300));
        return new MesureVue(mesures.save(mesure));
    }

    @Transactional
    public MesureVue actionCorrective(long mesureId, String action, Long auteur) {
        MesureControle mesure = mesures.findById(mesureId).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Passage de contrôle introuvable."));
        if (mesure.getStatut() == MesureControle.Statut.ACCEPTE) {
            throw erreur(HttpStatus.CONFLICT, "Ce contrôle est conforme : aucune action corrective n’est attendue.");
        }
        String texte = texte(action, 500, "Décrivez l’action corrective.");
        if (texte.length() < 3) throw erreur(HttpStatus.BAD_REQUEST, "Décrivez l’action corrective.");
        mesure.setActionCorrective(texte);
        mesure.setActionLe(Instant.now());
        mesure.setActionPar(auteur);
        return new MesureVue(mesure);
    }

    /** Série de Levey-Jennings sur la période, avec moyenne, écart-type, CV et biais observés (passages rejetés exclus). */
    public Serie serie(long materielId, Integer jours) {
        MaterielControle materiel = materiel(materielId);
        int periode = jours == null ? 30 : Math.max(7, Math.min(jours, 365));
        List<MesureControle> liste = mesures.findByMateriel_IdAndMesureLeAfterOrderByMesureLeAscIdAsc(materielId,
                Instant.now().minus(Duration.ofDays(periode)));
        List<BigDecimal> retenues = liste.stream().filter(m -> m.getStatut() != MesureControle.Statut.REJETE)
                .map(MesureControle::getValeur).toList();
        return new Serie(vue(materiel), periode, liste.stream().map(MesureVue::new).toList(), statistiques(retenues, materiel.getCible()));
    }

    static Statistiques statistiques(List<BigDecimal> valeurs, BigDecimal cible) {
        int n = valeurs.size();
        if (n == 0) return new Statistiques(0, null, null, null, null);
        double moyenne = valeurs.stream().mapToDouble(BigDecimal::doubleValue).average().orElse(0);
        Double ecart = null, cv = null;
        if (n > 1) {
            double somme = valeurs.stream().mapToDouble(v -> Math.pow(v.doubleValue() - moyenne, 2)).sum();
            ecart = Math.sqrt(somme / (n - 1));
            cv = moyenne == 0 ? null : ecart / Math.abs(moyenne) * 100;
        }
        Double biais = cible.signum() == 0 ? null : (moyenne - cible.doubleValue()) / cible.doubleValue() * 100;
        return new Statistiques(n, arrondi(moyenne, 4), ecart == null ? null : arrondi(ecart, 4),
                cv == null ? null : arrondi(cv, 2), biais == null ? null : arrondi(biais, 2));
    }

    private static BigDecimal arrondi(double valeur, int decimales) {
        BigDecimal resultat = BigDecimal.valueOf(valeur).setScale(decimales, RoundingMode.HALF_UP).stripTrailingZeros();
        return resultat.scale() < 0 ? resultat.setScale(0) : resultat;
    }

    // ------------------------------------------------------------------ Lien avec les résultats patients

    /** Appareils qui réalisent cet examen, avec l’état de leur contrôle, pour le choix à la saisie. */
    public List<AppareilDisponible> disponibles(int typeId) {
        return appareils.findAllByOrderByNomAsc().stream()
                .filter(a -> a.getTypeIds().contains(typeId) && a.getStatut() != Statut.HORS_SERVICE)
                .map(a -> {
                    EtatControle etat = etat(a, materiels.findByAppareil_IdAndTypeAnalyse_IdAndActifTrue(a.getId(), typeId));
                    String blocage = blocage(a, etat, true);
                    return new AppareilDisponible(a.getId(), a.getNom(), a.getStatut(), etat, blocage != null, blocage);
                }).toList();
    }

    /**
     * Vérifie qu’un résultat de cet examen peut être produit sur l’appareil (à la saisie) ou rendu (à la validation),
     * et retourne le nom de l’appareil.
     */
    public String verifier(long appareilId, int typeId, boolean saisie) {
        Appareil appareil = appareils.findById(appareilId).orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Appareil introuvable."));
        if (saisie && !appareil.getTypeIds().contains(typeId)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Cet examen n’est pas réalisé sur « " + appareil.getNom() + " ».");
        }
        EtatControle etat = etat(appareil, materiels.findByAppareil_IdAndTypeAnalyse_IdAndActifTrue(appareilId, typeId));
        String blocage = blocage(appareil, etat, saisie);
        if (blocage != null) throw erreur(HttpStatus.CONFLICT, blocage);
        return appareil.getNom();
    }

    private String blocage(Appareil appareil, EtatControle etat, boolean saisie) {
        if (saisie && appareil.getStatut() != Statut.EN_SERVICE) {
            String statut = switch (appareil.getStatut()) {
                case EN_PANNE -> "en panne";
                case MAINTENANCE -> "en maintenance";
                default -> "hors service";
            };
            return "« " + appareil.getNom() + " » est " + statut + " : utilisez un autre appareil.";
        }
        if (etat == EtatControle.REJETE) {
            return "Contrôle de qualité rejeté sur « " + appareil.getNom()
                    + " » : corrigez puis repassez un contrôle conforme avant de rendre des résultats.";
        }
        if (etat == EtatControle.A_REFAIRE) {
            return "« " + appareil.getNom() + " » a été réparé ou étalonné : repassez le contrôle de qualité avant de rendre des résultats.";
        }
        return null;
    }

    /** État du contrôle d’un appareil pour un ensemble de matériels actifs : le plus défavorable l’emporte. */
    EtatControle etat(Appareil appareil, List<MaterielControle> actifs) {
        EtatControle pire = EtatControle.SANS_CONTROLE;
        for (MaterielControle materiel : actifs) {
            EtatControle etat = etat(appareil, mesures.findFirstByMateriel_IdOrderByMesureLeDescIdDesc(materiel.getId()).orElse(null));
            if (etat.ordinal() > pire.ordinal()) pire = etat;
        }
        return pire;
    }

    private EtatControle etat(Appareil appareil, MesureControle derniere) {
        if (derniere != null && derniere.getStatut() == MesureControle.Statut.REJETE) return EtatControle.REJETE;
        Instant exige = appareil.getControleExigeDepuis();
        if (exige != null && (derniere == null || derniere.getMesureLe().isBefore(exige))) return EtatControle.A_REFAIRE;
        if (derniere == null || !derniere.getMesureLe().atZone(BAMAKO).toLocalDate().equals(aujourdhui())) return EtatControle.A_FAIRE;
        return derniere.getStatut() == MesureControle.Statut.ALERTE ? EtatControle.ALERTE : EtatControle.CONFORME;
    }

    // ------------------------------------------------------------------ Vues

    private AppareilVue vue(Appareil a, Map<Integer, TypeAnalyse> parId, List<MaterielControle> actifs) {
        LocalDate aujourdhui = aujourdhui();
        List<Examen> examens = a.getTypeIds().stream().map(parId::get).filter(Objects::nonNull)
                .map(t -> new Examen(t.getId(), t.getNom())).toList();
        return new AppareilVue(a.getId(), a.getNom(), a.getFabricant(), a.getModele(), a.getNumeroSerie(), a.getSection(), a.getStatut(),
                a.getMiseEnService(), a.getFrequenceMaintenance(), a.getFrequenceEtalonnage(), a.getDerniereMaintenance(),
                a.getDernierEtalonnage(), a.getProchaineMaintenance(), a.getProchainEtalonnage(),
                a.getProchaineMaintenance() != null && a.getProchaineMaintenance().isBefore(aujourdhui),
                a.getProchainEtalonnage() != null && a.getProchainEtalonnage().isBefore(aujourdhui),
                a.getNotes(), examens, actifs.size(), etat(a, actifs));
    }

    private MaterielVue vue(MaterielControle m) {
        MesureControle derniere = mesures.findFirstByMateriel_IdOrderByMesureLeDescIdDesc(m.getId()).orElse(null);
        LocalDate aujourdhui = aujourdhui();
        LocalDate peremption = m.getPeremption();
        return new MaterielVue(m.getId(), m.getAppareil().getId(), m.getAppareil().getNom(), m.getAppareil().getStatut(),
                m.getTypeAnalyse().getId(), m.getTypeAnalyse().getNom(), m.getParametre(), m.getCodeParametre(), m.getUnite(),
                m.getNiveau(), m.getLot(), m.getFabricant(), peremption, peremption != null && peremption.isBefore(aujourdhui),
                peremption != null && !peremption.isBefore(aujourdhui) && peremption.isBefore(aujourdhui.plusDays(31)),
                m.getCible(), m.getEcartType(), m.isActif(), derniere == null ? null : new MesureVue(derniere),
                m.isActif() ? etat(m.getAppareil(), derniere) : null);
    }

    private List<MaterielControle> materielsActifs(Appareil appareil) {
        return materiels.findAllByOrderByIdAsc().stream()
                .filter(m -> m.isActif() && m.getAppareil().getId().equals(appareil.getId())).toList();
    }

    private Appareil appareil(long id) {
        return appareils.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Appareil introuvable."));
    }

    private MaterielControle materiel(long id) {
        return materiels.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Contrôle introuvable."));
    }

    private Map<Integer, TypeAnalyse> typesParId() {
        return types.findAll().stream().collect(Collectors.toMap(TypeAnalyse::getId, Function.identity()));
    }

    static LocalDate aujourdhui() { return LocalDate.now(BAMAKO); }

    private BigDecimal nombre(BigDecimal valeur, String message) {
        if (valeur == null) throw erreur(HttpStatus.BAD_REQUEST, message);
        if (valeur.abs().compareTo(LIMITE) >= 0) throw erreur(HttpStatus.BAD_REQUEST, "Valeur hors de portée.");
        return valeur.setScale(Math.min(Math.max(valeur.scale(), 0), 4), RoundingMode.HALF_UP);
    }

    private String texte(String valeur, int limite, String message) {
        if (valeur == null || valeur.isBlank()) throw erreur(HttpStatus.BAD_REQUEST, message);
        String texte = valeur.strip();
        if (texte.length() > limite) throw erreur(HttpStatus.BAD_REQUEST, "Texte trop long (" + limite + " caractères au plus).");
        return texte;
    }

    private String facultatif(String valeur, int limite) {
        return valeur == null || valeur.isBlank() ? null : texte(valeur, limite, null);
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    // ------------------------------------------------------------------ Contrats

    public record AppareilSaisie(String nom, String fabricant, String modele, String numeroSerie, String section, LocalDate miseEnService,
                                 Integer frequenceMaintenance, Integer frequenceEtalonnage, String notes, List<Integer> typeIds) {}
    public record Examen(int id, String nom) {}
    public record AppareilVue(Long id, String nom, String fabricant, String modele, String numeroSerie, String section, Statut statut,
                              LocalDate miseEnService, Integer frequenceMaintenance, Integer frequenceEtalonnage,
                              LocalDate derniereMaintenance, LocalDate dernierEtalonnage, LocalDate prochaineMaintenance,
                              LocalDate prochainEtalonnage, boolean maintenanceEnRetard, boolean etalonnageEnRetard, String notes,
                              List<Examen> examens, int controlesActifs, EtatControle etatControle) {}
    public record InterventionSaisie(Nature nature, LocalDate date, String description, String intervenant) {}
    public record InterventionVue(Long id, Nature nature, LocalDate date, String description, String intervenant,
                                  Instant enregistreLe, Long auteur) {
        InterventionVue(InterventionAppareil i) {
            this(i.getId(), i.getNature(), i.getEffectueLe(), i.getDescription(), i.getIntervenant(), i.getEnregistreLe(), i.getAuteur());
        }
    }
    public record MaterielSaisie(Long appareilId, Integer typeId, String parametre, String unite, String niveau, String lot,
                                 String fabricant, LocalDate peremption, BigDecimal cible, BigDecimal ecartType, Boolean actif) {}
    public record MaterielVue(Long id, Long appareilId, String appareil, Statut statutAppareil, int typeId, String examen,
                              String parametre, String codeParametre, String unite, String niveau, String lot, String fabricant,
                              LocalDate peremption, boolean perime, boolean peremptionProche, BigDecimal cible, BigDecimal ecartType,
                              boolean actif, MesureVue derniere, EtatControle etat) {}
    public record MesureSaisie(BigDecimal valeur, String commentaire) {}
    public record MesureVue(Long id, BigDecimal valeur, BigDecimal z, MesureControle.Statut statut, String regles, Instant mesureLe,
                            Long auteur, String commentaire, String actionCorrective, Instant actionLe) {
        MesureVue(MesureControle m) {
            this(m.getId(), m.getValeur(), m.getZ(), m.getStatut(), m.getRegles(), m.getMesureLe(), m.getAuteur(),
                    m.getCommentaire(), m.getActionCorrective(), m.getActionLe());
        }
    }
    public record Statistiques(int n, BigDecimal moyenne, BigDecimal ecartType, BigDecimal cv, BigDecimal biais) {}
    public record Serie(MaterielVue controle, int jours, List<MesureVue> mesures, Statistiques statistiques) {}
    public record AppareilDisponible(Long id, String nom, Statut statut, EtatControle etatControle, boolean bloque, String message) {}
}
