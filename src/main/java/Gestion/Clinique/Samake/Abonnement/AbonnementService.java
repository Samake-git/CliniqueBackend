package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Abonnement.FactureAbonnement.Nature;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.TarifModule;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.Repository.TarifModuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Règles de l'abonnement d'une structure : souscription, renouvellement, activation et résiliation de modules,
 * émission des factures et effet des paiements sur les modules et l'échéance.
 *
 * <p>Principes :
 * <ul>
 *   <li>une structure a une seule échéance ({@link Structure#getAbonnementJusquau()}) pour tous ses modules ;</li>
 *   <li>ajouter un module pendant l'abonnement se paie au prorata jusqu'à l'échéance ;</li>
 *   <li>résilier un module prend effet à la fin de la période déjà payée ;</li>
 *   <li>le renouvellement reprend les modules actifs, moins ceux dont la résiliation est programmée ;</li>
 *   <li>un module n'est activé, et une échéance n'est prolongée, qu'après un paiement confirmé.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AbonnementService {
    static final Set<Nature> PERIODIQUES = EnumSet.of(Nature.SOUSCRIPTION, Nature.RENOUVELLEMENT);
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String SYSTEME = "Keneyaso (automatique)";

    private final StructureRepository structures;
    private final TarifModuleRepository tarifs;
    private final FactureAbonnementRepository factures;
    private final PaiementAbonnementRepository paiements;
    private final DemandeModuleRepository demandes;
    private final RappelAbonnementRepository rappels;
    private final ReglesAbonnement regles;
    private final PasserelleMobileMoney passerelle;

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public Vues.Abonnement vue(long structureId) {
        Structure structure = structure(structureId);
        LocalDate aujourdhui = regles.aujourdhui();
        Map<ModuleStructure, Long> grille = grilleTarifaire();
        Map<ModuleStructure, TarifModule> tarifsUsage = new EnumMap<>(ModuleStructure.class);
        tarifs.findAll().forEach(tarif -> tarifsUsage.put(tarif.getModule(), tarif));
        List<DemandeModule> enCours = demandesEnCours(structureId);
        List<FactureAbonnement> ouvertes = factures.findByStructureIdOrderByIdDesc(structureId).stream()
            .filter(FactureAbonnement::ouverte).toList();

        List<Vues.Module> modules = Arrays.stream(ModuleStructure.values()).map(module -> {
            Long tarif = grille.get(module);
            Optional<DemandeModule> demande = enCours.stream().filter(d -> d.getModule() == module).findFirst();
            Vues.StatutModule statut;
            if (structure.getModules().contains(module)) {
                statut = demande.filter(d -> d.getType() == DemandeModule.Type.RESILIATION).isPresent()
                    ? Vues.StatutModule.RESILIATION_PROGRAMMEE : Vues.StatutModule.ACTIF;
            } else if (demande.filter(d -> d.getType() == DemandeModule.Type.ACTIVATION).isPresent()) {
                statut = Vues.StatutModule.ACTIVATION_EN_ATTENTE;
            } else {
                statut = tarif == null ? Vues.StatutModule.TARIF_A_DEFINIR : Vues.StatutModule.DISPONIBLE;
            }
            TarifModule tarifUsage = tarifsUsage.get(module);
            Vues.Usage usage = tarifUsage == null || tarifUsage.getPrixUnitaire() == 0 ? null
                : new Vues.Usage(module.unite(), module.unites(), tarifUsage.getPrixUnitaire(), tarifUsage.getFranchiseMensuelle());
            return new Vues.Module(module, module.libelle(), module.description(), tarif, statut,
                demande.map(DemandeModule::getDateEffet).orElse(null), demande.map(DemandeModule::getId).orElse(null),
                demande.map(DemandeModule::getFactureId).orElse(null), usage);
        }).toList();

        boolean tarifsComplets = structure.getModules().stream().allMatch(grille::containsKey);
        long coutMensuel = structure.getModules().stream().mapToLong(m -> grille.getOrDefault(m, 0L)).sum();
        Long joursRestants = structure.getAbonnementJusquau() == null ? null
            : ChronoUnit.DAYS.between(aujourdhui, structure.getAbonnementJusquau());
        List<Vues.Rappel> derniersRappels = rappels.findTop10ByStructureIdOrderByIdDesc(structureId).stream()
            .map(r -> new Vues.Rappel(r.getEcheance(), r.getPalier(), r.getEnvoyeLe(), r.getObjet(), r.isCourrielEnvoye()))
            .toList();
        return new Vues.Abonnement(structure.getId(), structure.getNom(), etat(structure, aujourdhui), structure.isActive(),
            structure.getAbonnementJusquau(), joursRestants, coutMensuel, tarifsComplets, "XOF", modules,
            enCours.stream().map(this::vueDemande).toList(),
            ouvertes.stream().map(f -> resume(f, structure.getNom())).toList(),
            abonnementEnCours(structure, aujourdhui), passerelle.disponible(),
            passerelle.mode() == PasserelleMobileMoney.Mode.SIMULATION,
            ReglesAbonnement.DUREES_MOIS.stream().sorted().toList(), regles.tauxTva(),
            regles.fenetreRenouvellementJours(), derniersRappels);
    }

    @Transactional(readOnly = true)
    public Vues.Etat etatPourLePersonnel(long structureId) {
        Structure structure = structure(structureId);
        LocalDate aujourdhui = regles.aujourdhui();
        Vues.EtatAbonnement etat = etat(structure, aujourdhui);
        Long jours = structure.getAbonnementJusquau() == null ? null
            : ChronoUnit.DAYS.between(aujourdhui, structure.getAbonnementJusquau());
        String message = switch (etat) {
            case SUSPENDU -> "L’accès de votre structure est suspendu. Contactez Keneyaso.";
            case SANS_MODULE -> "Aucun module n’est souscrit. L’administrateur peut souscrire depuis « Mon abonnement ».";
            case EXPIRE -> "L’abonnement a expiré le " + JOUR.format(structure.getAbonnementJusquau())
                + ". Les services sont suspendus jusqu’au renouvellement.";
            case A_RENOUVELER -> jours == 0 ? "L’abonnement expire ce soir."
                : "L’abonnement expire dans " + jours + " jour" + (jours > 1 ? "s" : "") + " (le "
                + JOUR.format(structure.getAbonnementJusquau()) + ").";
            default -> null;
        };
        return new Vues.Etat(etat, structure.getAbonnementJusquau(), jours, message);
    }

    @Transactional(readOnly = true)
    public List<Vues.FactureResume> historique(long structureId) {
        String nom = structure(structureId).getNom();
        return factures.findByStructureIdOrderByIdDesc(structureId).stream().map(f -> resume(f, nom)).toList();
    }

    @Transactional(readOnly = true)
    public Vues.FactureDetail facture(long structureId, long factureId) {
        FactureAbonnement facture = factures.findByIdAndStructureId(factureId, structureId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
        return detail(facture);
    }

    // ------------------------------------------------------------------ demandes de la structure

    @Transactional
    public Vues.FactureResume demanderActivation(long structureId, ModuleStructure module, String auteur) {
        Structure structure = structure(structureId);
        verifierNonSuspendue(structure);
        LocalDate aujourdhui = regles.aujourdhui();
        if (!abonnementEnCours(structure, aujourdhui))
            throw conflit("Aucun abonnement n’est en cours : souscrivez d’abord en choisissant vos modules.");
        if (structure.getModules().contains(module)) throw conflit("Ce module est déjà actif.");
        if (demandesEnCours(structureId).stream().anyMatch(d -> d.getModule() == module && d.getType() == DemandeModule.Type.ACTIVATION))
            throw conflit("Une activation de ce module attend déjà son paiement.");
        long tarif = tarifObligatoire(module);

        FactureAbonnement facture = nouvelleFacture(Nature.ACTIVATION, structureId, auteur, aujourdhui);
        facture.setModule(module);
        LocalDate jusquau = structure.getAbonnementJusquau();
        if (jusquau == null) {
            facture.setPeriodeDebut(aujourdhui);
            facture.setPeriodeFin(aujourdhui.plusMonths(1).minusDays(1));
            facture.setMois(1);
            facture.getLignes().add(new LigneFactureAbonnement(module, "Activation du module " + module.libelle(),
                tarif, "1 mois", tarif));
        } else {
            long jours = ChronoUnit.DAYS.between(aujourdhui, jusquau) + 1;
            long montant = Math.ceilDiv(tarif * jours, 30L);
            facture.setPeriodeDebut(aujourdhui);
            facture.setPeriodeFin(jusquau);
            facture.setMois(0);
            facture.getLignes().add(new LigneFactureAbonnement(module, "Activation du module " + module.libelle()
                + " jusqu’à l’échéance commune", tarif, jours + " jour" + (jours > 1 ? "s" : "") + " au prorata", montant));
        }
        LocalDate limite = aujourdhui.plusDays(regles.delaiPaiementActivationJours());
        facture.setDateEcheance(limite.isAfter(facture.getPeriodeFin()) ? facture.getPeriodeFin() : limite);
        enregistrer(facture);

        DemandeModule demande = new DemandeModule();
        demande.setStructureId(structureId);
        demande.setType(DemandeModule.Type.ACTIVATION);
        demande.setModule(module);
        demande.setStatut(DemandeModule.Statut.EN_ATTENTE_PAIEMENT);
        demande.setFactureId(facture.getId());
        demande.setCreeLe(Instant.now());
        demande.setCreePar(auteur);
        demandes.save(demande);
        reglerSiGratuite(facture);
        return resume(facture, structure.getNom());
    }

    @Transactional
    public Vues.Demande demanderResiliation(long structureId, ModuleStructure module, String auteur) {
        Structure structure = structure(structureId);
        verifierNonSuspendue(structure);
        LocalDate aujourdhui = regles.aujourdhui();
        if (!structure.getModules().contains(module)) throw conflit("Ce module n’est pas actif.");
        List<DemandeModule> enCours = demandesEnCours(structureId);
        if (enCours.stream().anyMatch(d -> d.getModule() == module && d.getType() == DemandeModule.Type.RESILIATION))
            throw conflit("La résiliation de ce module est déjà programmée.");
        Set<ModuleStructure> restants = modulesAReconduire(structure, enCours);
        restants.remove(module);
        if (restants.isEmpty())
            throw conflit("Au moins un module doit rester actif. Pour clôturer votre espace, contactez Keneyaso.");
        verifierAucunPaiementEnCoursSurRenouvellement(structureId);

        LocalDate jusquau = structure.getAbonnementJusquau();
        DemandeModule demande = new DemandeModule();
        demande.setStructureId(structureId);
        demande.setType(DemandeModule.Type.RESILIATION);
        demande.setModule(module);
        demande.setStatut(DemandeModule.Statut.PROGRAMMEE);
        demande.setDateEffet(jusquau == null || jusquau.isBefore(aujourdhui) ? aujourdhui : jusquau.plusDays(1));
        demande.setCreeLe(Instant.now());
        demande.setCreePar(auteur);
        demandes.save(demande);
        if (!demande.getDateEffet().isAfter(aujourdhui)) appliquerResiliation(demande, structure);
        recomposerRenouvellement(structure, "Composition de l’abonnement modifiée");
        return vueDemande(demande);
    }

    @Transactional
    public void annulerDemande(long structureId, long demandeId) {
        DemandeModule demande = demandes.findByIdAndStructureId(demandeId, structureId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande introuvable."));
        if (!demande.enCours()) throw conflit("Cette demande est déjà traitée.");
        if (demande.getType() == DemandeModule.Type.ACTIVATION) {
            FactureAbonnement facture = factures.verrouiller(demande.getFactureId()).orElseThrow();
            if (paiements.existsByFactureIdAndStatut(facture.getId(), PaiementAbonnement.Statut.EN_ATTENTE))
                throw conflit("Un paiement de cette activation est en cours de validation.");
            if (facture.ouverte()) annulerFacture(facture, "Demande d’activation annulée par la structure");
        } else {
            verifierAucunPaiementEnCoursSurRenouvellement(structureId);
        }
        demande.setStatut(DemandeModule.Statut.ANNULEE);
        demande.setTraiteeLe(Instant.now());
        if (demande.getType() == DemandeModule.Type.RESILIATION)
            recomposerRenouvellement(structure(structureId), "Composition de l’abonnement modifiée");
    }

    /**
     * Facture de renouvellement (abonnement en cours ou récemment expiré, mêmes modules)
     * ou de souscription (aucun abonnement en cours, modules choisis).
     */
    @Transactional
    public Vues.FactureResume preparerRenouvellement(long structureId, int mois, Set<ModuleStructure> modulesChoisis, String auteur) {
        if (!ReglesAbonnement.DUREES_MOIS.contains(mois))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Durée possible : 1, 3, 6 ou 12 mois.");
        Structure structure = structure(structureId);
        verifierNonSuspendue(structure);
        LocalDate aujourdhui = regles.aujourdhui();
        boolean enCours = abonnementEnCours(structure, aujourdhui);
        if (enCours && structure.getAbonnementJusquau() == null)
            throw conflit("Votre abonnement est sans échéance : aucun renouvellement n’est nécessaire.");

        Set<ModuleStructure> actuels = modulesAReconduire(structure, demandesEnCours(structureId));
        Set<ModuleStructure> modules;
        Nature nature;
        if (enCours) {
            if (modulesChoisis != null && !modulesChoisis.isEmpty() && !modulesChoisis.equals(actuels))
                throw conflit("Pendant l’abonnement, ajoutez ou résiliez les modules un par un : le renouvellement reprend vos modules actifs.");
            modules = actuels;
            nature = Nature.RENOUVELLEMENT;
        } else {
            modules = modulesChoisis == null || modulesChoisis.isEmpty() ? actuels : EnumSet.copyOf(modulesChoisis);
            nature = !actuels.isEmpty() && modules.equals(actuels) ? Nature.RENOUVELLEMENT : Nature.SOUSCRIPTION;
        }
        if (modules.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez au moins un module.");
        Map<ModuleStructure, Long> grille = grilleTarifaire();
        List<String> sansTarif = modules.stream().filter(m -> !grille.containsKey(m)).map(ModuleStructure::libelle).toList();
        if (!sansTarif.isEmpty())
            throw conflit("Tarif non encore fixé par Keneyaso pour : " + String.join(", ", sansTarif) + ".");

        verifierAucunPaiementEnCoursSurRenouvellement(structureId);
        annulerRenouvellementsOuverts(structureId, "Remplacée par une nouvelle facture");
        LocalDate debut = enCours ? structure.getAbonnementJusquau().plusDays(1) : aujourdhui;
        FactureAbonnement facture = facturePeriodique(structureId, nature, modules, grille, mois, debut, auteur, aujourdhui);
        facture.setDateEcheance(enCours ? structure.getAbonnementJusquau() : aujourdhui);
        enregistrer(facture);
        reglerSiGratuite(facture);
        return resume(facture, structure.getNom());
    }

    // ------------------------------------------------------------------ effet des paiements

    /**
     * Applique une facture réglée. Appelée sous verrou de la facture, dans la transaction qui confirme le paiement.
     * @return la phrase décrivant l'effet, reprise sur le reçu
     */
    @Transactional
    public String appliquerFacturePayee(FactureAbonnement facture, Instant payeeLe) {
        if (!facture.ouverte()) throw new IllegalStateException("Facture non ouverte");
        facture.setStatut(FactureAbonnement.Statut.PAYEE);
        facture.setPayeeLe(payeeLe);
        Structure structure = structure(facture.getStructureId());
        LocalDate aujourdhui = regles.aujourdhui();
        String effet;
        switch (facture.getNature()) {
            case ACTIVATION -> {
                structure.getModules().add(facture.getModule());
                demandes.findByFactureId(facture.getId()).ifPresent(demande -> {
                    demande.setStatut(DemandeModule.Statut.APPLIQUEE);
                    demande.setTraiteeLe(Instant.now());
                });
                effet = "Module " + facture.getModule().libelle() + " activé"
                    + (structure.getAbonnementJusquau() == null ? "" : " jusqu’au " + JOUR.format(structure.getAbonnementJusquau()));
                structures.saveAndFlush(structure);
                recomposerRenouvellement(structure, "Module " + facture.getModule().libelle() + " ajouté à l’abonnement");
            }
            case SOUSCRIPTION, RENOUVELLEMENT -> {
                LocalDate jusquau = structure.getAbonnementJusquau();
                boolean continuite = jusquau != null && !jusquau.isBefore(aujourdhui.minusDays(1));
                LocalDate debut = continuite ? jusquau.plusDays(1) : aujourdhui;
                LocalDate fin = debut.plusMonths(facture.getMois()).minusDays(1);
                if (facture.getNature() == Nature.SOUSCRIPTION || !continuite) {
                    Set<ModuleStructure> modules = facture.getLignes().stream().map(LigneFactureAbonnement::getModule)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(ModuleStructure.class)));
                    structure.setModules(new HashSet<>(modules));
                    for (DemandeModule demande : demandesEnCours(structure.getId())) {
                        if (demande.getType() == DemandeModule.Type.ACTIVATION && modules.contains(demande.getModule())) continue;
                        demande.setStatut(DemandeModule.Statut.ANNULEE);
                        demande.setCommentaire("Remplacée par la " + (facture.getNature() == Nature.SOUSCRIPTION ? "souscription " : "facture ")
                            + facture.getNumero());
                        demande.setTraiteeLe(Instant.now());
                        if (demande.getFactureId() != null) factures.verrouiller(demande.getFactureId())
                            .filter(FactureAbonnement::ouverte).ifPresent(f -> annulerFacture(f, "Remplacée par " + facture.getNumero()));
                    }
                }
                structure.setAbonnementJusquau(fin);
                structures.saveAndFlush(structure);
                effet = (facture.getNature() == Nature.SOUSCRIPTION ? "Abonnement souscrit" : "Abonnement prolongé")
                    + " jusqu’au " + JOUR.format(fin);
            }
            case CONSOMMATION -> effet = "Consommation de " + ConsommationService.libelleMois(facture.getPeriodeDebut()) + " réglée";
            default -> throw new IllegalStateException();
        }
        return effet;
    }

    /**
     * Un module facturé uniquement à l'usage a un forfait nul : sa facture d'abonnement est réglée d'office,
     * seule la consommation sera facturée.
     */
    private void reglerSiGratuite(FactureAbonnement facture) {
        if (facture.ouverte() && facture.getMontantTtc() == 0) appliquerFacturePayee(facture, Instant.now());
    }

    @Transactional
    public void annulerFacture(FactureAbonnement facture, String motif) {
        if (!facture.ouverte()) throw conflit("Seule une facture non réglée peut être annulée.");
        facture.setStatut(FactureAbonnement.Statut.ANNULEE);
        facture.setAnnuleeLe(Instant.now());
        facture.setMotifAnnulation(motif);
        if (facture.getNature() == Nature.ACTIVATION) demandes.findByFactureId(facture.getId())
            .filter(DemandeModule::enCours).ifPresent(demande -> {
                demande.setStatut(DemandeModule.Statut.ANNULEE);
                demande.setCommentaire(motif);
                demande.setTraiteeLe(Instant.now());
            });
    }

    // ------------------------------------------------------------------ échéancier (appelé une fois par jour)

    @Transactional
    public boolean appliquerResiliationDue(long demandeId, LocalDate aujourdhui) {
        DemandeModule demande = demandes.findById(demandeId).orElseThrow();
        if (demande.getStatut() != DemandeModule.Statut.PROGRAMMEE || demande.getDateEffet().isAfter(aujourdhui)) return false;
        appliquerResiliation(demande, structure(demande.getStructureId()));
        return true;
    }

    @Transactional
    public boolean expirerActivationImpayee(long factureId) {
        FactureAbonnement facture = factures.verrouiller(factureId).orElseThrow();
        if (!facture.ouverte() || paiements.existsByFactureIdAndStatut(factureId, PaiementAbonnement.Statut.EN_ATTENTE)) return false;
        annulerFacture(facture, "Délai de paiement dépassé");
        return true;
    }

    /** Émet la facture de renouvellement quand l'échéance approche (ou vient de passer) et qu'aucune n'est ouverte. */
    @Transactional
    public Optional<FactureAbonnement> genererRenouvellementSiNecessaire(long structureId, LocalDate aujourdhui) {
        Structure structure = structure(structureId);
        LocalDate jusquau = structure.getAbonnementJusquau();
        if (!structure.isActive() || structure.getModules().isEmpty() || jusquau == null) return Optional.empty();
        long jours = ChronoUnit.DAYS.between(aujourdhui, jusquau);
        if (jours > regles.fenetreRenouvellementJours() || jours < -30) return Optional.empty();
        if (!factures.findByStructureIdAndStatutAndNatureIn(structureId, FactureAbonnement.Statut.EMISE, PERIODIQUES).isEmpty())
            return Optional.empty();
        Set<ModuleStructure> modules = modulesAReconduire(structure, demandesEnCours(structureId));
        Map<ModuleStructure, Long> grille = grilleTarifaire();
        if (modules.isEmpty() || !grille.keySet().containsAll(modules)) return Optional.empty();
        int mois = factures.findFirstByStructureIdAndStatutAndNatureInOrderByPayeeLeDesc(structureId,
                FactureAbonnement.Statut.PAYEE, PERIODIQUES).map(FactureAbonnement::getMois)
            .filter(ReglesAbonnement.DUREES_MOIS::contains).orElse(1);
        LocalDate debut = jours >= 0 ? jusquau.plusDays(1) : aujourdhui;
        FactureAbonnement facture = facturePeriodique(structureId, Nature.RENOUVELLEMENT, modules, grille, mois, debut,
            SYSTEME, aujourdhui);
        facture.setDateEcheance(jours >= 0 ? jusquau : aujourdhui);
        enregistrer(facture);
        reglerSiGratuite(facture);
        return Optional.of(facture);
    }

    // ------------------------------------------------------------------ outils

    Vues.EtatAbonnement etat(Structure structure, LocalDate aujourdhui) {
        if (!structure.isActive()) return Vues.EtatAbonnement.SUSPENDU;
        if (structure.getModules().isEmpty()) return Vues.EtatAbonnement.SANS_MODULE;
        LocalDate jusquau = structure.getAbonnementJusquau();
        if (jusquau == null) return Vues.EtatAbonnement.SANS_ECHEANCE;
        if (jusquau.isBefore(aujourdhui)) return Vues.EtatAbonnement.EXPIRE;
        if (ChronoUnit.DAYS.between(aujourdhui, jusquau) <= regles.fenetreRenouvellementJours()) return Vues.EtatAbonnement.A_RENOUVELER;
        return Vues.EtatAbonnement.ACTIF;
    }

    static boolean abonnementEnCours(Structure structure, LocalDate aujourdhui) {
        return structure.isActive() && !structure.getModules().isEmpty()
            && (structure.getAbonnementJusquau() == null || !structure.getAbonnementJusquau().isBefore(aujourdhui));
    }

    Structure structure(long structureId) {
        return structures.findById(structureId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Structure introuvable."));
    }

    Vues.FactureResume resume(FactureAbonnement f, String structureNom) {
        return new Vues.FactureResume(f.getId(), f.getNumero(), f.getNature(), f.getStatut(), f.getModule(),
            f.getPeriodeDebut(), f.getPeriodeFin(), f.getMois(), f.getDateEmission(), f.getDateEcheance(), f.getMontantTtc(),
            f.getDevise(), f.ouverte() && paiements.existsByFactureIdAndStatut(f.getId(), PaiementAbonnement.Statut.EN_ATTENTE),
            f.getStructureId(), structureNom);
    }

    Vues.FactureDetail detail(FactureAbonnement f) {
        Structure s = structure(f.getStructureId());
        return new Vues.FactureDetail(resume(f, s.getNom()),
            f.getLignes().stream().map(l -> new Vues.Ligne(l.getModule(), l.getDesignation(), l.getTarifMensuel(),
                l.getQuantite(), l.getMontant())).toList(),
            f.getMontantHt(), f.getTauxTva(), f.getMontantTva(), f.getMontantTtc(), f.getPayeeLe(), f.getMotifAnnulation(),
            regles.emetteur(), new Vues.Partie(s.getNom(), s.getAdresse(), s.getTelephone(), s.getEmail(), s.getAgrement()),
            paiements.findByFactureIdOrderByIdDesc(f.getId()).stream().map(AbonnementService::vuePaiement).toList());
    }

    static Vues.Paiement vuePaiement(PaiementAbonnement p) {
        return new Vues.Paiement(p.getId(), p.getFacture().getId(), p.getFacture().getNumero(), p.getMoyen(), p.getStatut(),
            p.getMontant(), p.getDevise(), masquer(p.getTelephone()), p.getReferenceInterne(), p.getReferenceOperateur(),
            p.getRecuNumero(), p.getInitieLe(), p.getConfirmeLe(), p.getMessage(), p.getAnomalie(), p.getEffet(),
            p.getEnregistrePar());
    }

    static String masquer(String telephone) {
        if (telephone == null || telephone.length() < 4) return telephone;
        return "•••• " + telephone.substring(telephone.length() - 4);
    }

    private Vues.Demande vueDemande(DemandeModule d) {
        return new Vues.Demande(d.getId(), d.getType(), d.getModule(), d.getModule().libelle(), d.getStatut(), d.getDateEffet(),
            d.getFactureId(), d.getCreeLe(), d.getCreePar());
    }

    List<DemandeModule> demandesEnCours(long structureId) {
        return demandes.findByStructureIdAndStatutIn(structureId,
            EnumSet.of(DemandeModule.Statut.EN_ATTENTE_PAIEMENT, DemandeModule.Statut.PROGRAMMEE));
    }

    private Set<ModuleStructure> modulesAReconduire(Structure structure, List<DemandeModule> enCours) {
        Set<ModuleStructure> modules = EnumSet.noneOf(ModuleStructure.class);
        modules.addAll(structure.getModules());
        enCours.stream().filter(d -> d.getType() == DemandeModule.Type.RESILIATION).map(DemandeModule::getModule)
            .forEach(modules::remove);
        return modules;
    }

    private void appliquerResiliation(DemandeModule demande, Structure structure) {
        structure.getModules().remove(demande.getModule());
        structures.saveAndFlush(structure);
        demande.setStatut(DemandeModule.Statut.APPLIQUEE);
        demande.setTraiteeLe(Instant.now());
    }

    /** Une facture de renouvellement ouverte ne reflète plus les modules : on la remplace. */
    private void recomposerRenouvellement(Structure structure, String motif) {
        boolean remplacee = false;
        for (FactureAbonnement ouverte : factures.findByStructureIdAndStatutAndNatureIn(structure.getId(),
                FactureAbonnement.Statut.EMISE, EnumSet.of(Nature.RENOUVELLEMENT))) {
            if (paiements.existsByFactureIdAndStatut(ouverte.getId(), PaiementAbonnement.Statut.EN_ATTENTE)) continue;
            annulerFacture(ouverte, motif);
            remplacee = true;
        }
        if (remplacee) genererRenouvellementSiNecessaire(structure.getId(), regles.aujourdhui());
    }

    private void annulerRenouvellementsOuverts(long structureId, String motif) {
        factures.findByStructureIdAndStatutAndNatureIn(structureId, FactureAbonnement.Statut.EMISE, PERIODIQUES)
            .forEach(f -> annulerFacture(f, motif));
    }

    private void verifierAucunPaiementEnCoursSurRenouvellement(long structureId) {
        boolean enCours = factures.findByStructureIdAndStatutAndNatureIn(structureId, FactureAbonnement.Statut.EMISE, PERIODIQUES)
            .stream().anyMatch(f -> paiements.existsByFactureIdAndStatut(f.getId(), PaiementAbonnement.Statut.EN_ATTENTE));
        if (enCours) throw conflit("Un paiement de renouvellement est en cours de validation. Réessayez dans quelques minutes.");
    }

    private void verifierNonSuspendue(Structure structure) {
        if (!structure.isActive()) throw conflit("L’accès de votre structure est suspendu. Contactez Keneyaso.");
    }

    private FactureAbonnement facturePeriodique(long structureId, Nature nature, Set<ModuleStructure> modules,
                                                Map<ModuleStructure, Long> grille, int mois, LocalDate debut,
                                                String auteur, LocalDate aujourdhui) {
        FactureAbonnement facture = nouvelleFacture(nature, structureId, auteur, aujourdhui);
        facture.setPeriodeDebut(debut);
        facture.setPeriodeFin(debut.plusMonths(mois).minusDays(1));
        facture.setMois(mois);
        modules.stream().sorted().forEach(module -> {
            long tarif = grille.get(module);
            facture.getLignes().add(new LigneFactureAbonnement(module, "Module " + module.libelle(), tarif,
                mois + " mois", Math.multiplyExact(tarif, mois)));
        });
        return facture;
    }

    FactureAbonnement nouvelleFacture(Nature nature, long structureId, String auteur, LocalDate aujourdhui) {
        FactureAbonnement facture = new FactureAbonnement();
        facture.setNature(nature);
        facture.setStructureId(structureId);
        facture.setDateEmission(aujourdhui);
        facture.setCreeLe(Instant.now());
        facture.setCreePar(auteur);
        facture.setTauxTva(regles.tauxTva());
        return facture;
    }

    void enregistrer(FactureAbonnement facture) {
        long ht = facture.getLignes().stream().mapToLong(LigneFactureAbonnement::getMontant).sum();
        facture.setMontantHt(ht);
        facture.setMontantTva(regles.tva(ht));
        facture.setMontantTtc(ht + facture.getMontantTva());
        factures.saveAndFlush(facture);
        facture.setNumero(String.format("FA-%d-%06d", facture.getDateEmission().getYear(), facture.getId()));
        factures.saveAndFlush(facture);
    }

    private Map<ModuleStructure, Long> grilleTarifaire() {
        Map<ModuleStructure, Long> grille = new EnumMap<>(ModuleStructure.class);
        for (TarifModule tarif : tarifs.findAll()) grille.put(tarif.getModule(), tarif.getMontantMensuel());
        return grille;
    }

    private long tarifObligatoire(ModuleStructure module) {
        return tarifs.findById(module).map(TarifModule::getMontantMensuel)
            .orElseThrow(() -> conflit("Le tarif de ce module n’est pas encore fixé par Keneyaso."));
    }

    static ResponseStatusException conflit(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
