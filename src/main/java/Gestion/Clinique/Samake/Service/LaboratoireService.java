package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Model.Analyse.Etape;
import Gestion.Clinique.Samake.Repository.*;
import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import Gestion.Clinique.Samake.Maternite.Grossesse;
import Gestion.Clinique.Samake.Maternite.GrossesseRepository;
import Gestion.Clinique.Samake.QualiteLabo.QualiteLaboratoire;

import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import static Gestion.Clinique.Samake.Model.ReferenceLaboratoire.Classement.*;

@Service
@Transactional(readOnly = true)
public class LaboratoireService {
    private final AnalyseRepository analyses;
    private final ConsultationRepository consultations;
    private final TypeAnalyseRepository types;
    private final ResultatExamenRepository resultats;
    private final UtilisateurRepository utilisateurs;
    private final RapportLaboratoireRepository rapports;
    private final SuiviCritiqueRepository suivis;
    private final GrossesseRepository grossesses;
    private final CatalogueLaboratoire catalogueReference;
    private final QualiteLaboratoire qualite;
    private final AideLaboratoire aide;
    private final ResultatsLaboratoirePatient reglement;
    private final FacturationService facturation;

    public LaboratoireService(AnalyseRepository analyses, ConsultationRepository consultations,
                             TypeAnalyseRepository types, ResultatExamenRepository resultats,
                             UtilisateurRepository utilisateurs, RapportLaboratoireRepository rapports,
                             SuiviCritiqueRepository suivis, GrossesseRepository grossesses,
                             CatalogueLaboratoire catalogueReference, QualiteLaboratoire qualite, AideLaboratoire aide,
                             ResultatsLaboratoirePatient reglement, FacturationService facturation) {
        this.reglement = reglement;
        this.facturation = facturation;
        this.qualite = qualite;
        this.aide = aide;
        this.grossesses = grossesses;
        this.catalogueReference = catalogueReference;
        this.analyses = analyses;
        this.consultations = consultations;
        this.types = types;
        this.resultats = resultats;
        this.utilisateurs = utilisateurs;
        this.rapports = rapports;
        this.suivis = suivis;
    }

    public Slice<Vue> lister(Integer consultation, Etape etape, int page) {
        return lister(consultation, etape, false, page);
    }

    public Slice<Vue> lister(Integer consultation, Etape etape, boolean urgentes, int page) {
        return lister(consultation, etape, urgentes, null, page);
    }

    /** {@code file} : « reception » ou « saisie », les deux temps de l'étape PRELEVEE à la paillasse. */
    public Slice<Vue> lister(Integer consultation, Etape etape, boolean urgentes, String file, int page) {
        if (page < 0 || page > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        var pagination = PageRequest.of(page, 30);
        Slice<Analyse> demandes;
        if ("reception".equals(file)) {
            demandes = analyses.aReceptionner(pagination);
        } else if ("saisie".equals(file)) {
            demandes = analyses.aSaisir(pagination);
        } else if (urgentes) {
            demandes = analyses.findByPrioriteAndEtapeInOrderByIdDesc(Analyse.Priorite.URGENT,
                    List.of(Etape.DEMANDEE, Etape.PRELEVEE, Etape.A_VALIDER), pagination);
        } else if (consultation != null) {
            demandes = analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdDesc(consultation, pagination);
        } else if (etape != null) {
            demandes = analyses.findByEtapeOrderByIdDesc(etape, pagination);
        } else {
            demandes = analyses.findByEtapeIsNotNullOrderByIdDesc(pagination);
        }
        return vues(demandes);
    }

    private Slice<Vue> vues(Slice<Analyse> demandes) {
        var reglees = reglement.reglees(demandes.getContent());
        return demandes.map(a -> new Vue(a, reglees.contains(a.getId())));
    }

    /** Vue avec l'état du règlement à la caisse, pour que le laborantin sache s'il peut prélever. */
    private Vue vue(Analyse analyse) { return new Vue(analyse, reglement.regle(analyse)); }

    /**
     * Sur le terrain, le médecin ne suit que les examens qu'il a prescrits : sans droit de paillasse ni de validation
     * (et hors administration), la liste et les fiches se limitent à ses propres demandes. Renvoie son id, ou null.
     */
    public static Long prescripteurSeul(Utilisateur u) {
        if (u == null || u.getRoleType() == null || "ADMIN".equals(u.getRoleType().getNom())) return null;
        if ("MEDECIN".equals(u.getRoleType().getNom())) return u.getId();
        var droits = u.permissionsEffectives();
        return droits.contains("LABORATOIRE.UPDATE") || droits.contains("LABORATOIRE.VALIDER") ? null : u.getId();
    }

    public static boolean peutLireAnalyse(Analyse analyse, Utilisateur lecteur) {
        if (lecteur == null || lecteur.getRoleType() == null) return false;
        Long prescripteur = prescripteurSeul(lecteur);
        return prescripteur == null || (analyse.getUser() != null && prescripteur.equals(analyse.getUser().getId()));
    }

    public Slice<Vue> lister(Integer consultation, Etape etape, boolean urgentes, String file, int page, Utilisateur lecteur) {
        Long prescripteur = prescripteurSeul(lecteur);
        if (prescripteur == null) return lister(consultation, etape, urgentes, file, page);
        if (page < 0 || page > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        return vues(analyses.demandesDe(prescripteur, consultation, etape, urgentes, PageRequest.of(page, 30)));
    }

    /** Dernières demandes d'un patient que ce lecteur a le droit de suivre (la sage-femme : les siennes), résultat masqué tant qu'il n'est pas rendu. */
    public List<Vue> duPatient(Long patientId, Utilisateur lecteur) {
        return analyses.findTop50ByPatient_IdAndEtapeIsNotNullOrderByIdDesc(patientId).stream().filter(a -> peutLireAnalyse(a, lecteur))
                .map(this::vue).map(v -> pourLecteur(v, lecteur)).toList();
    }

    /**
     * Le médecin qui a seulement demandé l'examen n'en voit le résultat qu'une fois validé par le laboratoire et payé à la
     * caisse, comme le compte rendu remis au patient. Le laboratoire et la direction voient tout.
     */
    public Vue pourLecteur(Vue vue, Utilisateur lecteur) {
        if (prescripteurSeul(lecteur) == null) return vue;
        Boolean regle = vue.regle() != null ? vue.regle() : Boolean.valueOf(reglement.regle(vue.id()));
        return vue.etape() == Etape.VALIDEE && regle ? vue : vue.sansResultat();
    }

    /** Résultat publiable pour ce lecteur (prescripteur seul : validé et payé). */
    public boolean resultatAccessible(int id, Utilisateur lecteur) {
        if (prescripteurSeul(lecteur) == null) return true;
        return analyses.findById(id).filter(a -> a.getEtape() == Etape.VALIDEE).map(reglement::regle).orElse(false);
    }

    /** Un compte rendu par consultation : visible du prescripteur seul s'il a demandé au moins un de ses examens. */
    public boolean consultationVisible(int consultationId, Utilisateur lecteur) {
        Long prescripteur = prescripteurSeul(lecteur);
        if (prescripteur == null) return true;
        var demandes = analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdAsc(consultationId);
        // Aucune analyse : rien à cacher, le compte rendu répond « aucune analyse demandée » et non « un autre médecin ».
        return demandes.isEmpty() || demandes.stream().anyMatch(a -> a.getUser() != null && prescripteur.equals(a.getUser().getId()));
    }

    /** Refuse la fiche d'une demande faite par un autre médecin. */
    public void verifierLecture(int id, Utilisateur lecteur) {
        Long prescripteur = prescripteurSeul(lecteur);
        if (prescripteur == null) return;
        Analyse a = analyses.findById(id).filter(x -> x.getEtape() != null)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
        if (!peutLireAnalyse(a, lecteur))
            throw erreur(HttpStatus.FORBIDDEN, "Cette demande a été faite par un autre médecin.");
    }

    public Vue consulter(int id) {
        return analyses.findById(id).filter(a -> a.getEtape() != null).map(this::vue)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
    }

    @Transactional
    public Vue demander(int consultationId, int typeId, Utilisateur auteur) {
        return demander(consultationId, typeId, Analyse.Priorite.ROUTINE, null, null, auteur);
    }

    @Transactional
    public Vue demander(int consultationId, int typeId, Analyse.Priorite priorite, String renseignements, String bilan,
                        Utilisateur auteur) {
        var droits = auteur.permissionsEffectives();
        boolean consultations = droits.contains(Permission.CONSULTATIONS_READ.code());
        if (!consultations && !droits.contains(Permission.MATERNITE_CREATE.code())) {
            throw erreur(HttpStatus.FORBIDDEN, "La consultation doit être accessible à votre compte.");
        }
        Consultation consultation = this.consultations.findById(consultationId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        // La sage-femme n'ouvre pas les consultations : elle demande des analyses seulement pour une grossesse en cours.
        if (!consultations && !grossesses.existsByPatient_IdAndStatut(consultation.getPatient().getId(), Grossesse.Statut.EN_COURS)) {
            throw erreur(HttpStatus.FORBIDDEN, "Vous pouvez demander des analyses seulement pour une patiente dont la grossesse est suivie ici.");
        }
        if (consultation.getTicket() == null) {
            throw erreur(HttpStatus.CONFLICT, "La consultation doit être reliée à un ticket.");
        }
        TypeAnalyse type = types.findById(typeId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        float prix = type.getPrix();
        long tarif = Math.round((double) prix);
        if (prix != tarif || tarif < 0 || tarif > 100_000_000) {
            throw erreur(HttpStatus.BAD_REQUEST, "Configurez un tarif entier en FCFA.");
        }
        Analyse analyse = new Analyse();
        analyse.setPatient(consultation.getPatient());
        analyse.setConsultation(consultation);
        analyse.setTypeAnalyse(type);
        analyse.setCategorieAnalyse(aide.categorie(type.getDiscipline()));
        analyse.setUser(utilisateurs.getReferenceById(auteur.getId()));
        analyse.setTarifVisite(tarif);
        analyse.setDateAnalyse(Date.from(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant()));
        analyse.setEtat("En Attente");
        analyse.setEtape(Etape.DEMANDEE);
        Analyse.Priorite niveau = priorite == null ? Analyse.Priorite.ROUTINE : priorite;
        analyse.setPriorite(niveau);
        analyse.setDemandeLe(Gestion.Clinique.Samake.HorsLigne.SaisieHorsLigne.maintenant());
        analyse.setDelaiMinutes(delai(type, niveau));
        analyse.setBilan(texteFacultatif(bilan, 120));
        analyse.setRenseignements(texteFacultatif(renseignements, 300));
        Analyse enregistree = analyses.save(analyse);
        // La facture de la visite est souvent déjà ouverte (consultation payée) : l'analyse s'y ajoute d'office,
        // la caisse voit le reste à payer sans rien rechercher.
        facturation.facturerAnalysePrescrite(consultation.getTicket().getId(), enregistree.getId());
        return new Vue(enregistree);
    }

    /** Délai cible de l’examen ; sans réglage : 24 h en routine, 2 h en urgence. */
    public static int delai(TypeAnalyse type, Analyse.Priorite priorite) {
        Integer minutes = priorite == Analyse.Priorite.URGENT ? type.getDelaiUrgence() : type.getDelaiRoutine();
        return minutes != null ? minutes : priorite == Analyse.Priorite.URGENT ? 120 : 1440;
    }

    @Transactional
    public Vue changerPriorite(int id, Analyse.Priorite priorite, Long auteurId) {
        if (priorite == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez la priorité.");
        Analyse analyse = verrouiller(id);
        if (analyse.getEtape() == Etape.VALIDEE || analyse.getEtape() == Etape.ANNULEE) {
            throw erreur(HttpStatus.CONFLICT, "Cette demande est déjà terminée.");
        }
        if (analyse.getPriorite() == priorite) return new Vue(analyse);
        analyse.setPriorite(priorite);
        analyse.setDelaiMinutes(delai(analyse.getTypeAnalyse(), priorite));
        historiser(analyse, "PRIORITE", auteurId, priorite == Analyse.Priorite.URGENT ? "Urgent" : "Routine");
        return new Vue(analyse);
    }

    /** Code d’échantillon proposé : L + date + numéro de la demande (unique dans la structure). */
    public static String codeEchantillon(long numeroAnalyse) {
        return "L" + java.time.format.DateTimeFormatter.ofPattern("yyMMdd").withZone(java.time.ZoneId.of("Africa/Bamako"))
                .format(Instant.now()) + "-" + String.format("%05d", numeroAnalyse);
    }

    @Transactional
    public Vue prelever(int id, String code, String nature, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.DEMANDEE);
        // Paiement avant prélèvement : on ne prélève pas une analyse non réglée, sauf urgence (la vie du patient
        // passe avant la caisse) ; le prélèvement en urgence non réglé est tracé pour la régularisation.
        boolean regle = reglement.regle(analyse);
        if (!regle && analyse.getPriorite() != Analyse.Priorite.URGENT) {
            throw erreur(HttpStatus.CONFLICT, analyse.getTypeAnalyse().getNom()
                    + " n’est pas encore réglée : faites-la régler à la caisse avant le prélèvement (seules les urgences passent avant).");
        }
        if (!regle) historiser(analyse, "PRELEVEMENT_AVANT_PAIEMENT", auteurId, "Urgence : à régulariser à la caisse");
        analyse.setPreleveLe(Instant.now());
        analyse.setPrelevePar(auteurId);
        boolean suivi = code != null || nature != null;
        if (!suivi && analyse.getTypeAnalyse().getReferences().stream().anyMatch(r -> r.typeReference() != null)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Les analyses structurées exigent un échantillon identifié.");
        }
        if (suivi && (code == null || code.isBlank())) code = codeEchantillon(analyse.getNumero());
        analyse.setCodeEchantillon(suivi ? texte(code, 60, "Indiquez le code de l’échantillon.") : null);
        analyse.setNatureEchantillon(suivi ? texte(nature, 120, "Indiquez la nature de l’échantillon.") : null);
        historiser(analyse, "PRELEVEMENT", auteurId, suivi ? analyse.getCodeEchantillon() + " · " + analyse.getNatureEchantillon() : null);
        analyse.setEtape(Etape.PRELEVEE);
        return new Vue(analyse);
    }

    @Transactional
    public Vue reception(int id, boolean accepte, String motif, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.PRELEVEE);
        if (analyse.getCodeEchantillon() == null || analyse.getRecuLe() != null || analyse.getSaisiLe() != null) {
            throw erreur(HttpStatus.CONFLICT, "Cette réception ne peut plus être enregistrée.");
        }
        if (accepte) {
            analyse.setRecuLe(Instant.now());
            analyse.setRecuPar(auteurId);
            historiser(analyse, "RECEPTION", auteurId, analyse.getCodeEchantillon());
        } else {
            historiser(analyse, "REFUS_ECHANTILLON", auteurId,
                    analyse.getCodeEchantillon() + " · " + texte(motif, 300, "Indiquez le motif du refus."));
            analyse.setCodeEchantillon(null);
            analyse.setNatureEchantillon(null);
            analyse.setPreleveLe(null);
            analyse.setPrelevePar(null);
            analyse.setEtape(Etape.DEMANDEE);
        }
        return new Vue(analyse);
    }

    @Transactional
    public Vue retourSaisie(int id, String motif, Instant saisieAttendue, Utilisateur auteur) {
        verifierHabilitationPublication(auteur);
        Long auteurId = auteur.getId();
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.A_VALIDER);
        verifierSaisie(analyse, saisieAttendue);
        historiser(analyse, "RETOUR_SAISIE", auteurId, texte(motif, 300, "Indiquez le motif du retour."));
        analyse.setEtape(Etape.PRELEVEE);
        return new Vue(analyse);
    }

    @Transactional
    public Vue saisir(int id, String valeur, List<MesureLaboratoire> mesures, Long auteurId) {
        return saisir(id, valeur, mesures, null, auteurId);
    }

    /** Saisie des résultats ; l’appareil choisi doit être en service et son contrôle de qualité ne doit pas être rejeté. */
    @Transactional
    public Vue saisir(int id, String valeur, List<MesureLaboratoire> mesures, Long appareilId, Long auteurId) {
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.PRELEVEE);
        if (analyse.getCodeEchantillon() != null && analyse.getRecuLe() == null) {
            throw erreur(HttpStatus.CONFLICT, "Enregistrez la réception de l’échantillon avant la saisie.");
        }
        String appareil = appareilId == null ? null : qualite.verifier(appareilId, analyse.getTypeAnalyse().getId(), true);
        analyse.setAppareilId(appareilId);
        analyse.setAppareilUtilise(appareil);
        List<ReferenceLaboratoire> catalogue = analyse.getTypeAnalyse().getReferences();
        List<MesureLaboratoire> lignes = verifierMesures(analyse, mesures, catalogue, analyse.getMesures());
        analyse.getMesures().clear();
        analyse.getMesures().addAll(lignes);
        if (lignes.isEmpty()) {
            analyse.setBrouillonResultat(texte(valeur, 2000, "Saisissez le résultat."));
        } else {
            analyse.setBrouillonResultat(null);
        }
        analyse.setSaisiLe(Instant.now().truncatedTo(ChronoUnit.MICROS));
        analyse.setSaisiPar(auteurId);
        historiser(analyse, "SAISIE", auteurId, appareil == null ? null : "Appareil : " + appareil);
        analyse.setEtape(Etape.A_VALIDER);
        return new Vue(analyse);
    }

    public List<MesureLaboratoire> classer(int id, List<MesureLaboratoire> mesures, Integer revision) {
        Analyse analyse = analyses.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
        if (revision != null) {
            attendre(analyse, Etape.VALIDEE);
            if (!revision.equals(analyse.getVersionRapport())) {
                throw erreur(HttpStatus.CONFLICT, "Ouvrez la dernière version publiée avant de la rectifier.");
            }
            return mesuresRectifiees(analyse, rapport(id, revision), mesures);
        }
        attendre(analyse, Etape.PRELEVEE);
        return verifierMesures(analyse, mesures, analyse.getTypeAnalyse().getReferences(), analyse.getMesures());
    }

    @Transactional
    public Vue valider(int id, Instant saisieAttendue, String communication, String conclusion, Utilisateur auteur) {
        verifierHabilitationPublication(auteur);
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.A_VALIDER);
        verifierSaisie(analyse, saisieAttendue);
        if (analyse.getAppareilId() != null) qualite.verifier(analyse.getAppareilId(), analyse.getTypeAnalyse().getId(), false);
        return produireRapport(analyse, auteur, 1, analyse.getTypeAnalyse().getNom(), null, communication, conclusion);
    }

    @Transactional
    public Vue rectifier(int id, int revision, List<MesureLaboratoire> mesures, String valeur, String motif,
                         String communication, String conclusion, Utilisateur auteur) {
        verifierHabilitationPublication(auteur);
        Analyse analyse = verrouiller(id);
        attendre(analyse, Etape.VALIDEE);
        if (analyse.getVersionRapport() == null || analyse.getVersionRapport() != revision) {
            throw erreur(HttpStatus.CONFLICT, "Ouvrez la dernière version publiée avant de la rectifier.");
        }
        RapportLaboratoire precedent = rapport(id, revision);
        String motifValide = texte(motif, 300, "Indiquez le motif du rectificatif.");
        List<MesureLaboratoire> lignes = mesuresRectifiees(analyse, precedent, mesures);
        analyse.getMesures().clear();
        analyse.getMesures().addAll(lignes);
        analyse.setBrouillonResultat(lignes.isEmpty() ? texte(valeur, 2000, "Saisissez le résultat.") : null);
        return produireRapport(analyse, auteur, revision + 1, precedent.getExamen(), motifValide, communication, conclusion);
    }

    private void verifierHabilitationPublication(Utilisateur auteur) {
        if (auteur == null || auteur.getRoleType() == null || !"LABORANTIN".equals(auteur.getRoleType().getNom())
                || !auteur.permissionsEffectives().contains(Permission.LABORATOIRE_VALIDER.code())) {
            throw erreur(HttpStatus.FORBIDDEN, "La publication nécessite un compte de laboratoire habilité.");
        }
    }

    private List<MesureLaboratoire> mesuresRectifiees(Analyse analyse, RapportLaboratoire precedent, List<MesureLaboratoire> mesures) {
        var nomsPublies = precedent.getMesures().stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet());
        List<ReferenceLaboratoire> catalogue = analyse.getTypeAnalyse().getReferences().stream()
                .filter(reference -> nomsPublies.contains(cle(reference.parametre()))).toList();
        List<MesureLaboratoire> lignes = verifierMesures(analyse, mesures, catalogue, precedent.getMesures());
        if (!lignes.stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet()).equals(nomsPublies)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Conservez les paramètres du compte rendu à rectifier.");
        }
        return lignes;
    }

    public RapportLaboratoire rapport(int id, int revision) {
        RapportLaboratoire rapport = rapports.findByAnalyseIdAndRevision(id, revision)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Compte rendu introuvable."));
        // Initialise la collection dans la transaction de lecture, y compris si Open Session in View est désactivé.
        org.hibernate.Hibernate.initialize(rapport.getMesures());
        return rapport;
    }

    private Vue produireRapport(Analyse analyse, Utilisateur auteur, int revision, String examen,
                                String motif, String communication, String conclusion) {
        boolean critique = analyse.getMesures().stream().anyMatch(mesure -> {
            var classement = mesure.classement();
            return classement == CRITIQUE_BAS || classement == CRITIQUE_HAUT;
        });
        String communicationValidee = critique
                ? texte(communication, 500, "Documentez le contact ou la tentative de contact pour le résultat critique.")
                : texteFacultatif(communication, 500);
        Instant publication = Instant.now();
        rapports.save(new RapportLaboratoire(analyse, revision, auteur, publication, examen, motif, communicationValidee,
                texteFacultatif(conclusion, 2000)));
        if (critique) suivis.save(new SuiviCritique(analyse.getId(), revision, publication));
        analyse.setVersionRapport(revision);
        Utilisateur validateur = utilisateurs.getReferenceById(auteur.getId());
        if (analyse.getMesures().isEmpty()) publier(analyse, validateur, Date.from(publication), examen, null);
        else analyse.getMesures().forEach(mesure -> publier(analyse, validateur, Date.from(publication), examen, mesure));
        analyse.setEtape(Etape.VALIDEE);
        analyse.setEtat("Traiter");
        analyse.setTermineLe(publication);
        analyse.setTerminePar(auteur.getId());
        historiser(analyse, revision == 1 ? "PUBLICATION" : "RECTIFICATIF", auteur.getId(), motif);
        return new Vue(analyse);
    }

    /** Celui qui a seulement demandé des analyses ne voit que les valeurs critiques de ses propres patients. */
    public long suivisEnAttente(Utilisateur lecteur) {
        Long prescripteur = prescripteurSeul(lecteur);
        return suivis.compterEnAttente(prescripteur == null, prescripteur == null ? 0 : prescripteur);
    }

    public Slice<Alerte> alertes(boolean historique, int page, Utilisateur lecteur) {
        Long prescripteur = prescripteurSeul(lecteur);
        if (page < 0 || page > 100_000) throw erreur(HttpStatus.BAD_REQUEST, "Page invalide.");
        return suivis.file(historique, prescripteur == null, prescripteur == null ? 0 : prescripteur, PageRequest.of(page, 20)).map(suivi -> {
            Analyse analyse = analyses.findById(suivi.getAnalyseId())
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
            return alerte(suivi, analyse);
        });
    }

    @Transactional
    public Alerte contact(long id, NouvelleTentative demande, Long auteurId) {
        Analyse analyse = analyses.verrouillerPourSuivi(id)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Suivi introuvable."));
        SuiviCritique suivi = suivis.findById(id).orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Suivi introuvable."));
        String reference = texte(demande.reference(), 36, "Référence de saisie manquante.");
        try {
            if (!java.util.UUID.fromString(reference).toString().equals(reference)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException exception) {
            throw erreur(HttpStatus.BAD_REQUEST, "Référence de saisie invalide.");
        }
        String destinataire = texte(demande.destinataire(), 120, "Indiquez le destinataire.");
        String note = texteFacultatif(demande.note(), 500);
        if (demande.canal() == null || demande.issue() == null) {
            throw erreur(HttpStatus.BAD_REQUEST, "Indiquez le canal et l’issue du contact.");
        }
        var precedent = suivi.getContacts().stream().filter(c -> c.getReference().equals(reference)).findFirst();
        if (precedent.isPresent()) {
            var contact = precedent.get();
            if (!Objects.equals(contact.getAuteurId(), auteurId) || !contact.getDestinataire().equals(destinataire)
                    || contact.getCanal() != demande.canal() || contact.getIssue() != demande.issue() || !Objects.equals(contact.getNote(), note)) {
                throw erreur(HttpStatus.CONFLICT, "Cette référence correspond à une autre tentative.");
            }
            return alerte(suivi, analyse);
        }
        if (!Objects.equals(analyse.getVersionRapport(), suivi.getRevision()) || suivi.getConfirmeLe() != null) {
            throw erreur(HttpStatus.CONFLICT, "Ce suivi est déjà clôturé ou concerne une version remplacée.");
        }
        suivi.ajouter(new SuiviCritique.Contact(reference, Instant.now(), auteurId, destinataire, demande.canal(), demande.issue(), note));
        return alerte(suivi, analyse);
    }

    private Alerte alerte(SuiviCritique suivi, Analyse analyse) {
        RapportLaboratoire document = rapport(suivi.getAnalyseId(), suivi.getRevision());
        return new Alerte(suivi.getId(), suivi.getAnalyseId(), suivi.getRevision(), document.getPatient(), document.getExamen(),
                suivi.getOuvertLe(), suivi.getConfirmeLe(), Objects.equals(analyse.getVersionRapport(), suivi.getRevision()),
                document.getCommunicationCritique(), List.copyOf(suivi.getContacts()));
    }

    public record NouvelleTentative(String reference, String destinataire, SuiviCritique.Canal canal,
                                    SuiviCritique.Issue issue, String note) {}
    public record Alerte(Long id, int analyseId, int revision, String patient, String examen, Instant ouvertLe,
                        Instant confirmeLe, boolean versionActive, String notePublication, List<SuiviCritique.Contact> contacts) {}

    public List<ReferenceLaboratoire> references(int typeId) {
        return types.findById(typeId).map(type -> List.copyOf(type.getReferences()))
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
    }

    @Transactional
    public List<ReferenceLaboratoire> enregistrerReferences(int typeId, List<ReferenceLaboratoire> references) {
        verifierTaille(references);
        List<ReferenceLaboratoire> valides = references.stream().map(this::referenceValidee).toList();
        verifierDoublons(valides);
        TypeAnalyse type = types.findForUpdateById(typeId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        type.getReferences().clear();
        type.getReferences().addAll(valides);
        return valides;
    }

    public List<ReferenceLaboratoire> apercuImport(int typeId, List<ImportReferencesLaboratoire.Ligne> lignes) {
        if (!types.existsById(typeId)) throw erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable.");
        List<ReferenceLaboratoire> valides = lignes.stream().map(ligne -> {
            try {
                return referenceValidee(ligne.reference());
            } catch (ResponseStatusException exception) {
                throw erreur(HttpStatus.BAD_REQUEST, "Ligne " + ligne.numero() + " · " + exception.getReason());
            }
        }).toList();
        verifierDoublons(valides);
        return valides;
    }

    private void verifierDoublons(List<ReferenceLaboratoire> references) {
        var cles = new HashSet<List<String>>();
        for (var reference : references) {
            if (!cles.add(List.of(cle(reference.parametre()), cle(Objects.toString(reference.contexte(), ""))))) {
                throw erreur(HttpStatus.BAD_REQUEST, "Deux références possèdent le même paramètre et le même contexte.");
            }
        }
    }

    private void publier(Analyse analyse, Utilisateur validateur, Date date, String examen, MesureLaboratoire mesure) {
        ResultatExamen resultat = new ResultatExamen();
        resultat.setAnalyse(analyse);
        resultat.setNomExamen(examen);
        resultat.setVersionRapport(analyse.getVersionRapport());
        resultat.setUser(validateur);
        resultat.setDateExamen(date);
        if (mesure == null) {
            resultat.setResultat(analyse.getBrouillonResultat());
        } else {
            ReferenceLaboratoire reference = mesure.reference();
            resultat.setNomExamen(resultat.getNomExamen() + " · " + reference.parametre());
            resultat.setResultat(mesure.valeur());
            resultat.setUnite(reference.unite());
            resultat.setNorme(reference.libelle());
            resultat.setContexteReference(reference.contexte());
            resultat.setCommentaire(mesure.commentaire());
            resultat.setClassement(mesure.classement());
        }
        resultats.save(resultat);
    }

    private List<MesureLaboratoire> verifierMesures(Analyse analyse, List<MesureLaboratoire> mesures,
                                                    List<ReferenceLaboratoire> catalogue, List<MesureLaboratoire> precedentes) {
        List<MesureLaboratoire> recues = mesures == null ? List.of() : mesures;
        verifierTaille(recues);
        // Les paramètres calculés ne se saisissent pas : ils sont recalculés à partir des valeurs mesurées.
        var calcules = catalogue.stream().filter(r -> r.calcul() != null).map(r -> cle(r.parametre())).collect(Collectors.toSet());
        List<MesureLaboratoire> entrees = recues.stream().filter(m -> m == null || m.reference() == null
                || m.reference().parametre() == null || !calcules.contains(cle(m.reference().parametre()))).toList();
        var referencesPrecedentes = precedentes.stream().map(MesureLaboratoire::reference).toList();
        var valides = entrees.stream().map(mesure -> {
            if (mesure == null) throw erreur(HttpStatus.BAD_REQUEST, "Renseignez chaque paramètre.");
            var reference = referenceValidee(mesure.reference());
            boolean reglee = java.util.stream.Stream.concat(catalogue.stream(), referencesPrecedentes.stream())
                    .anyMatch(r -> r.typeReference() != null && cle(r.parametre()).equals(cle(reference.parametre())));
            if ((reglee || reference.typeReference() != null)
                    && !catalogue.contains(reference) && !referencesPrecedentes.contains(reference)) {
                throw erreur(HttpStatus.BAD_REQUEST, "Sélectionnez une référence du catalogue pour " + reference.parametre() + ".");
            }
            if (reglee && reference.typeReference() == null) {
                throw erreur(HttpStatus.BAD_REQUEST, "Une référence structurée est requise pour " + reference.parametre() + ".");
            }
            String saisie = texte(mesure.valeur(), 2000, "Saisissez une valeur pour chaque paramètre.");
            var possibles = reference.listeValeurs();
            String valeur = possibles.isEmpty() ? saisie : possibles.stream().filter(v -> cle(v).equals(cle(saisie))).findFirst()
                    .orElseThrow(() -> erreur(HttpStatus.BAD_REQUEST, "Choisissez une valeur de la liste pour " + reference.parametre() + "."));
            String commentaire = texteFacultatif(mesure.commentaire(), 255);
            var classement = reference.classer(valeur);
            if (classement == A_VERIFIER && commentaire == null) {
                throw erreur(HttpStatus.BAD_REQUEST, "Documentez la valeur non numérique pour " + reference.parametre() + ".");
            }
            return new MesureLaboratoire(reference, valeur, commentaire, classement);
        }).toList();
        var parametres = valides.stream().map(m -> cle(m.reference().parametre())).collect(Collectors.toSet());
        if (parametres.size() != valides.size()) {
            throw erreur(HttpStatus.BAD_REQUEST, "Saisissez un résultat et une seule référence applicable par paramètre.");
        }
        if (catalogue.stream().anyMatch(r -> r.typeReference() != null && r.calcul() == null && !parametres.contains(cle(r.parametre())))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez tous les paramètres structurés du catalogue.");
        }
        List<MesureLaboratoire> toutes = new ArrayList<>(valides);
        toutes.addAll(calculer(analyse, valides, catalogue));
        return toutes;
    }

    // ------------------------------------------------------------------ Normes selon le patient et calculs

    /** Sexe, âge au prélèvement et grossesse en cours : ce qui détermine la norme applicable. */
    public ReferenceLaboratoire.Profil profil(Analyse analyse) {
        Patient patient = analyse.getPatient();
        String sexe = sexe(patient.getSexe());
        LocalDate jour = analyse.getPreleveLe() != null ? LocalDate.ofInstant(analyse.getPreleveLe(), ZoneOffset.UTC)
                : LocalDate.now(ZoneOffset.UTC);
        Integer jours = null;
        if (patient.getDateNaissance() != null) {
            long ecart = ChronoUnit.DAYS.between(patient.getDateNaissance(), jour);
            jours = ecart < 0 ? null : (int) Math.min(ecart, 50_000);
        } else if (patient.getAge() > 0) {
            jours = patient.getAge() * 365 + 182;
        }
        boolean enceinte = "F".equals(sexe) && grossesses.existsByPatient_IdAndStatut(patient.getId(), Grossesse.Statut.EN_COURS);
        return new ReferenceLaboratoire.Profil(sexe, jours, enceinte);
    }

    static String sexe(String valeur) {
        if (valeur == null) return null;
        return switch (valeur.strip().toUpperCase(Locale.ROOT)) {
            case "M", "H", "HOMME", "MASCULIN" -> "M";
            case "F", "FEMME", "FÉMININ", "FEMININ" -> "F";
            default -> null;
        };
    }

    /** Pour chaque paramètre, la norme la plus précise qui s’applique au patient (aucune si aucune ne s’applique). */
    public static List<ReferenceLaboratoire> choisir(List<ReferenceLaboratoire> references, ReferenceLaboratoire.Profil profil) {
        Map<String, ReferenceLaboratoire> retenues = new LinkedHashMap<>();
        for (ReferenceLaboratoire reference : references) {
            if (!reference.sApplique(profil)) continue;
            String cle = reference.parametre().strip().toLowerCase(Locale.ROOT);
            ReferenceLaboratoire actuelle = retenues.get(cle);
            if (actuelle == null || reference.specificite() > actuelle.specificite()) retenues.put(cle, reference);
        }
        return List.copyOf(retenues.values());
    }

    private List<MesureLaboratoire> calculer(Analyse analyse, List<MesureLaboratoire> saisies, List<ReferenceLaboratoire> catalogue) {
        var formules = catalogue.stream().filter(r -> r.calcul() != null).toList();
        if (formules.isEmpty()) return List.of();
        var profil = profil(analyse);
        Map<String, Double> variables = new HashMap<>();
        for (MesureLaboratoire mesure : saisies) {
            BigDecimal nombre = ReferenceLaboratoire.decimal(mesure.valeur());
            if (mesure.reference().code() != null && nombre != null) variables.put(mesure.reference().code(), nombre.doubleValue());
        }
        if (profil.ageJours() != null) variables.put("AGE", profil.ageJours() / 365.25);
        if (profil.sexe() != null) variables.put("FEMME", "F".equals(profil.sexe()) ? 1.0 : 0.0);
        List<MesureLaboratoire> resultats = new ArrayList<>();
        for (ReferenceLaboratoire reference : choisir(formules, profil)) {
            Double resultat = FormuleLaboratoire.evaluer(reference.calcul(), variables);
            if (resultat == null) continue;
            String valeur = BigDecimal.valueOf(resultat)
                    .setScale(reference.decimales() == null ? 2 : reference.decimales(), RoundingMode.HALF_UP).toPlainString();
            if (reference.code() != null) variables.put(reference.code(), Double.parseDouble(valeur));
            resultats.add(new MesureLaboratoire(reference, valeur, "Valeur calculée", reference.classer(valeur)));
        }
        return resultats;
    }

    // ------------------------------------------------------------------ Antériorité et compte rendu groupé

    public ContexteSaisie contexte(int id) {
        Analyse analyse = analyses.findById(id).filter(a -> a.getEtape() != null)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
        var profil = profil(analyse);
        return new ContexteSaisie(libelle(profil), profil.sexe(), profil.ageJours(), profil.enceinte(),
                choisir(analyse.getTypeAnalyse().getReferences(), profil), List.copyOf(anteriorites(analyse).values()));
    }

    private static String libelle(ReferenceLaboratoire.Profil profil) {
        List<String> morceaux = new ArrayList<>();
        morceaux.add(profil.sexe() == null ? "Sexe non renseigné" : "F".equals(profil.sexe()) ? "Femme" : "Homme");
        Integer jours = profil.ageJours();
        if (jours == null) morceaux.add("âge inconnu");
        else if (jours < 31) morceaux.add(jours + " jour(s)");
        else if (jours < 730) morceaux.add((jours / 30) + " mois");
        else morceaux.add((int) (jours / 365.25) + " ans");
        if (profil.enceinte()) morceaux.add("enceinte");
        return String.join(" · ", morceaux);
    }

    /** Dernier résultat publié de chaque paramètre pour ce patient, avant la demande en cours. */
    private Map<String, Anteriorite> anteriorites(Analyse analyse) {
        Instant avant = analyse.getPreleveLe() != null ? analyse.getPreleveLe() : Instant.now();
        Map<String, Anteriorite> resultat = new LinkedHashMap<>();
        var analysesVues = new HashSet<Integer>();
        for (RapportLaboratoire rapport : rapports.findTop100ByPatientIdOrderByPublieLeDesc(analyse.getPatient().getId())) {
            if (rapport.getAnalyseId() == analyse.getId() || !rapport.getPublieLe().isBefore(avant)
                    || !analysesVues.add(rapport.getAnalyseId())) continue;
            for (MesureLaboratoire mesure : rapport.getMesures()) {
                resultat.putIfAbsent(cle(mesure.reference().parametre()), new Anteriorite(mesure.reference().parametre(),
                        mesure.reference().code(), mesure.valeur(), mesure.reference().unite(), mesure.classement(),
                        rapport.getPublieLe(), rapport.getAnalyseId(), rapport.getExamen()));
            }
        }
        return resultat;
    }

    static final String IMPRESSION = "COMPTE_RENDU_IMPRIME";
    private static final java.time.ZoneId BAMAKO = java.time.ZoneId.of("Africa/Bamako");

    /**
     * Comptes rendus validés un jour donné, une ligne par demande (consultation) : le biologiste coche et imprime en lot.
     * « imprimeLe » n'est rempli que si l'impression est postérieure à la dernière validation (un rectificatif la remet à imprimer).
     */
    @Transactional(readOnly = true)
    public List<CompteRenduAImprimer> comptesRendusDuJour(LocalDate jour) {
        LocalDate date = jour == null ? LocalDate.now(BAMAKO) : jour;
        Instant debut = date.atStartOfDay(BAMAKO).toInstant();
        Instant fin = date.plusDays(1).atStartOfDay(BAMAKO).toInstant();
        Map<Integer, Consultation> demandes = new LinkedHashMap<>();
        for (Analyse analyse : analyses.findByEtapeAndTermineLeBetweenOrderByTermineLeAsc(Etape.VALIDEE, debut, fin)) {
            if (analyse.getConsultation() != null) demandes.putIfAbsent(analyse.getConsultation().getId(), analyse.getConsultation());
        }
        List<CompteRenduAImprimer> lignes = new ArrayList<>();
        if (demandes.isEmpty()) return lignes;
        // Tous les examens de la journée sont lus ensemble, avec leur règlement : la liste s'ouvre vite même un jour chargé.
        Map<Integer, List<Analyse>> parConsultation = analyses.findByConsultation_IdInAndEtapeIsNotNullOrderByIdAsc(demandes.keySet()).stream()
                .filter(a -> a.getEtape() != Etape.ANNULEE).collect(java.util.stream.Collectors.groupingBy(a -> a.getConsultation().getId()));
        var reglees = reglement.reglees(parConsultation.values().stream().flatMap(List::stream).toList());
        for (Consultation consultation : demandes.values()) {
            List<Analyse> examens = parConsultation.getOrDefault(consultation.getId(), List.of());
            List<Analyse> validees = examens.stream().filter(a -> a.getEtape() == Etape.VALIDEE).toList();
            Instant derniere = validees.stream().map(Analyse::getTermineLe).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
            Instant imprime = validees.stream().flatMap(a -> a.getJournal().stream())
                    .filter(e -> IMPRESSION.equals(e.action())).map(EvenementLaboratoire::date).max(Comparator.naturalOrder()).orElse(null);
            Patient patient = consultation.getPatient();
            lignes.add(new CompteRenduAImprimer(consultation.getId(),
                    consultation.getTicket() == null ? null : consultation.getTicket().getId(),
                    ((patient.getPrenom() == null ? "" : patient.getPrenom()) + " " + (patient.getNom() == null ? "" : patient.getNom())).strip(),
                    patient.getNumeroDossier(), validees.stream().map(a -> a.getTypeAnalyse().getNom()).toList(),
                    examens.size() - validees.size(), derniere,
                    imprime != null && derniere != null && !imprime.isBefore(derniere) ? imprime : null,
                    validees.stream().allMatch(a -> reglees.contains(a.getId()))));
        }
        lignes.sort(Comparator.comparing(CompteRenduAImprimer::derniereValidation, Comparator.nullsLast(Comparator.reverseOrder())));
        return lignes;
    }

    /** Trace l'impression des comptes rendus (journal de chaque examen validé) : on sait ce qui a été remis et quand. */
    @Transactional
    public void tracerImpression(List<Integer> consultationIds, Long auteurId) {
        if (consultationIds == null || consultationIds.isEmpty() || consultationIds.size() > 100) {
            throw erreur(HttpStatus.BAD_REQUEST, "Choisissez de 1 à 100 comptes rendus.");
        }
        for (Integer id : new java.util.LinkedHashSet<>(consultationIds)) {
            if (id == null) continue;
            for (Analyse analyse : analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdDesc(id, PageRequest.of(0, 60)).getContent()) {
                if (analyse.getEtape() == Etape.VALIDEE) historiser(analyse, IMPRESSION, auteurId, "Compte rendu V" + analyse.getVersionRapport());
            }
        }
    }

    public CompteRendu compteRendu(int consultationId) { return compteRendu(consultationId, false); }

    /** paye : n'y mettre que les examens réglés à la caisse (les autres restent « en cours » pour le prescripteur). */
    public CompteRendu compteRendu(int consultationId, boolean paye) {
        Consultation consultation = consultations.findById(consultationId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Consultation introuvable."));
        var demandes = analyses.findByConsultation_IdAndEtapeIsNotNullOrderByIdDesc(consultationId, PageRequest.of(0, 60))
                .getContent().stream().sorted(Comparator.comparingInt(Analyse::getId)).toList();
        if (demandes.isEmpty()) throw erreur(HttpStatus.NOT_FOUND, "Aucune analyse demandée pour cette consultation.");
        Patient patient = consultation.getPatient();
        Map<String, List<ExamenCompteRendu>> sections = new LinkedHashMap<>();
        List<EnCours> enCours = new ArrayList<>();
        Instant derniere = null;
        ReferenceLaboratoire.Profil profil = null;
        for (Analyse analyse : demandes) {
            if (analyse.getEtape() == Etape.ANNULEE) continue;
            if (profil == null || analyse.getPreleveLe() != null) profil = profil(analyse);
            if (analyse.getVersionRapport() == null || (paye && !reglement.regle(analyse))) {
                enCours.add(new EnCours(analyse.getId(), analyse.getTypeAnalyse().getNom(), analyse.getEtape()));
                continue;
            }
            RapportLaboratoire rapport = rapport(analyse.getId(), analyse.getVersionRapport());
            var precedents = anteriorites(analyse);
            List<LigneCompteRendu> lignes = rapport.getMesures().stream().map(mesure -> {
                Anteriorite avant = precedents.get(cle(mesure.reference().parametre()));
                BigDecimal variation = variation(mesure, avant);
                BigDecimal seuil = mesure.reference().delta() == null ? null : ReferenceLaboratoire.decimal(mesure.reference().delta());
                return new LigneCompteRendu(mesure, avant, variation, variation != null && seuil != null && variation.abs().compareTo(seuil) > 0);
            }).toList();
            String discipline = analyse.getTypeAnalyse().getDiscipline() == null ? "Autres examens" : analyse.getTypeAnalyse().getDiscipline();
            sections.computeIfAbsent(discipline, d -> new ArrayList<>()).add(new ExamenCompteRendu(analyse.getId(),
                    rapport.getExamen(), rapport.getRevision(), rapport.getPublieLe(), rapport.getValidateur(),
                    rapport.getMotifRectification(), rapport.getTexte(), rapport.getConclusion(), rapport.getCodeEchantillon(),
                    rapport.getNatureEchantillon(), rapport.getPreleveLe(), rapport.getRecuLe(), lignes));
            if (derniere == null || rapport.getPublieLe().isAfter(derniere)) derniere = rapport.getPublieLe();
        }
        var ordonnees = sections.entrySet().stream()
                .sorted(Comparator.comparingInt(e -> CatalogueLaboratoire.ordreDiscipline(e.getKey())))
                .map(e -> new Section(e.getKey(), List.copyOf(e.getValue()))).toList();
        Utilisateur medecin = consultation.getMedecin();
        String prescripteur = medecin == null ? null : ((medecin.getPrenom() == null ? "" : medecin.getPrenom()) + " "
                + (medecin.getNom() == null ? "" : medecin.getNom())).strip();
        String sexe = sexe(patient.getSexe());
        return new CompteRendu(consultationId, consultation.getTicket() == null ? null : consultation.getTicket().getId(),
                new PatientCompteRendu(patient.getId(), ((patient.getPrenom() == null ? "" : patient.getPrenom()) + " "
                        + (patient.getNom() == null ? "" : patient.getNom())).strip(), patient.getNumeroDossier(),
                        sexe == null ? null : "F".equals(sexe) ? "Femme" : "Homme", patient.getAgeActuel(), patient.getDateNaissance(),
                        patient.getDateNaissanceEstimee(), profil != null && profil.enceinte()),
                prescripteur == null || prescripteur.isEmpty() ? null : prescripteur, consultation.getDateCreation(),
                ordonnees, enCours, derniere, enCours.isEmpty());
    }

    private static BigDecimal variation(MesureLaboratoire mesure, Anteriorite avant) {
        if (avant == null || !Objects.equals(avant.unite(), mesure.reference().unite())) return null;
        BigDecimal actuelle = ReferenceLaboratoire.decimal(mesure.valeur());
        BigDecimal precedente = ReferenceLaboratoire.decimal(avant.valeur());
        if (actuelle == null || precedente == null || precedente.signum() == 0) return null;
        return actuelle.subtract(precedente).multiply(BigDecimal.valueOf(100)).divide(precedente.abs(), 0, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ Catalogue de référence

    public CatalogueVue catalogue() {
        Map<String, TypeAnalyse> importes = new HashMap<>();
        for (TypeAnalyse type : types.findAll()) if (type.getCodeCatalogue() != null) importes.putIfAbsent(type.getCodeCatalogue(), type);
        return new CatalogueVue(catalogueReference.version(), catalogueReference.examens().stream().map(examen -> {
            TypeAnalyse type = importes.get(examen.code());
            return new ExamenCatalogue(examen.code(), examen.nom(), examen.discipline(), examen.echantillon(), examen.loinc(),
                    examen.parametres(), examen.references(), type == null ? null : type.getId(), type == null ? null : type.getNom());
        }).toList());
    }

    @Transactional
    public List<TypeAnalyse> importerCatalogue(List<ChoixCatalogue> choix) {
        if (choix == null || choix.isEmpty() || choix.size() > 100) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez les examens à ajouter.");
        var existants = types.findAll().stream().map(TypeAnalyse::getCodeCatalogue).filter(Objects::nonNull).collect(Collectors.toSet());
        var codes = new HashSet<String>();
        List<TypeAnalyse> crees = new ArrayList<>();
        for (ChoixCatalogue ligne : choix) {
            if (ligne == null) throw erreur(HttpStatus.BAD_REQUEST, "Choisissez les examens à ajouter.");
            var examen = catalogueReference.examen(ligne.code())
                    .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Examen absent du catalogue de référence."));
            if (existants.contains(examen.code()) || !codes.add(examen.code())) {
                throw erreur(HttpStatus.CONFLICT, examen.nom() + " est déjà dans votre catalogue.");
            }
            if (ligne.prix() == null || ligne.prix() < 0 || ligne.prix() > 100_000_000) {
                throw erreur(HttpStatus.BAD_REQUEST, "Indiquez un tarif entier en FCFA pour " + examen.nom() + ".");
            }
            TypeAnalyse type = new TypeAnalyse();
            type.setNom(examen.nom());
            type.setPrix(ligne.prix());
            appliquer(type, examen);
            crees.add(types.save(type));
        }
        return crees;
    }

    @Transactional
    public TypeAnalyse appliquerCatalogue(int typeId, String code) {
        var examen = catalogueReference.examen(code)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Examen absent du catalogue de référence."));
        TypeAnalyse type = types.findForUpdateById(typeId)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Type d’analyse introuvable."));
        if (types.findAll().stream().anyMatch(t -> t.getId() != typeId && code.equals(t.getCodeCatalogue()))) {
            throw erreur(HttpStatus.CONFLICT, examen.nom() + " est déjà relié à un autre examen de votre catalogue.");
        }
        appliquer(type, examen);
        return type;
    }

    private void appliquer(TypeAnalyse type, CatalogueLaboratoire.Examen examen) {
        List<ReferenceLaboratoire> references = examen.references().stream().map(this::referenceValidee).toList();
        verifierDoublons(references);
        type.setDiscipline(examen.discipline());
        aide.categorie(examen.discipline());
        type.setCodeCatalogue(examen.code());
        type.setEchantillon(examen.echantillon());
        type.setLoinc(examen.loinc());
        if (type.getDelaiRoutine() == null) type.setDelaiRoutine(examen.delaiRoutine());
        if (type.getDelaiUrgence() == null) type.setDelaiUrgence(examen.delaiUrgence());
        type.getReferences().clear();
        type.getReferences().addAll(references);
    }

    public record ChoixCatalogue(String code, Long prix) {}
    public record ExamenCatalogue(String code, String nom, String discipline, String echantillon, String loinc,
                                  List<String> parametres, List<ReferenceLaboratoire> references, Integer typeId, String typeNom) {}
    public record CatalogueVue(String version, List<ExamenCatalogue> examens) {}
    public record Anteriorite(String parametre, String code, String valeur, String unite,
                              ReferenceLaboratoire.Classement classement, Instant publieLe, int analyseId, String examen) {}
    public record ContexteSaisie(String profil, String sexe, Integer ageJours, boolean enceinte,
                                 List<ReferenceLaboratoire> normes, List<Anteriorite> anteriorites) {}
    public record LigneCompteRendu(MesureLaboratoire mesure, Anteriorite anteriorite, BigDecimal variation, boolean variationImportante) {}
    public record ExamenCompteRendu(int analyseId, String examen, int revision, Instant publieLe, String validateur,
                                    String motifRectification, String texte, String conclusion, String codeEchantillon,
                                    String natureEchantillon, Instant preleveLe, Instant recuLe, List<LigneCompteRendu> lignes) {}
    public record Section(String discipline, List<ExamenCompteRendu> examens) {}
    public record EnCours(int analyseId, String examen, Etape etape) {}
    public record PatientCompteRendu(Long id, String nom, String numeroDossier, String sexe, Integer age, LocalDate dateNaissance,
                                     Boolean dateNaissanceEstimee, boolean enceinte) {}
    public record CompteRenduAImprimer(int consultationId, Long ticketId, String patient, String numeroDossier, List<String> examens,
                                       int enCours, Instant derniereValidation, Instant imprimeLe, boolean regle) {}
    public record CompteRendu(int consultationId, Long ticketId, PatientCompteRendu patient, String prescripteur, Date demandeLe,
                              List<Section> sections, List<EnCours> enCours, Instant derniereValidation, boolean complet) {}

    private void verifierTaille(List<?> lignes) {
        if (lignes == null || lignes.size() > 50) {
            throw erreur(HttpStatus.BAD_REQUEST, "Renseignez au maximum 50 lignes.");
        }
    }

    private ReferenceLaboratoire referenceValidee(ReferenceLaboratoire reference) {
        if (reference == null) throw erreur(HttpStatus.BAD_REQUEST, "Renseignez chaque paramètre.");
        String nom = texte(reference.parametre(), 100, "Indiquez le nom du paramètre.");
        String unite = texteFacultatif(reference.unite(), 30);
        String contexte = texteFacultatif(reference.contexte(), 120);
        var type = reference.typeReference();
        // Champs du catalogue de référence : code, LOINC, critères patient, valeurs possibles, formule.
        String code = texteFacultatif(reference.code(), 30);
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z][A-Z0-9_]*")) throw erreur(HttpStatus.BAD_REQUEST, "Code de paramètre invalide pour " + nom + ".");
        }
        String loinc = texteFacultatif(reference.loinc(), 20);
        if (loinc != null && !loinc.matches("[0-9]{1,7}-[0-9]")) throw erreur(HttpStatus.BAD_REQUEST, "Code LOINC invalide pour " + nom + ".");
        String sexe = texteFacultatif(reference.sexe(), 1);
        if (sexe != null && !sexe.equals("M") && !sexe.equals("F")) throw erreur(HttpStatus.BAD_REQUEST, "Sexe de la norme : M ou F.");
        Integer ageMin = reference.ageMinJours();
        Integer ageMax = reference.ageMaxJours();
        if ((ageMin != null && (ageMin < 0 || ageMin > 50_000)) || (ageMax != null && (ageMax <= 0 || ageMax > 50_000))
                || (ageMin != null && ageMax != null && ageMin >= ageMax)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez la tranche d’âge de la norme " + nom + ".");
        }
        Boolean grossesse = Boolean.TRUE.equals(reference.grossesse()) ? Boolean.TRUE : null;
        String valeurs = texteFacultatif(reference.valeurs(), 255);
        if (valeurs != null) valeurs = String.join("|", new ReferenceLaboratoire(nom, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, valeurs, null, null, null).listeValeurs());
        if (valeurs != null && valeurs.isEmpty()) valeurs = null;
        String calcul = texteFacultatif(reference.calcul(), 255);
        Integer decimales = reference.decimales();
        if (decimales != null && (decimales < 0 || decimales > 6)) throw erreur(HttpStatus.BAD_REQUEST, "Décimales : de 0 à 6.");
        String delta = texteFacultatif(reference.delta(), 16);
        if (delta != null) {
            BigDecimal ecart = ReferenceLaboratoire.decimal(delta);
            if (ecart == null || ecart.signum() <= 0 || ecart.compareTo(BigDecimal.valueOf(1000)) > 0) {
                throw erreur(HttpStatus.BAD_REQUEST, "Écart d’alerte (delta) invalide pour " + nom + ".");
            }
            delta = format(ecart);
        }
        if (calcul != null) {
            if (type != ReferenceLaboratoire.TypeReference.QUANTITATIVE) {
                throw erreur(HttpStatus.BAD_REQUEST, "Seul un paramètre quantitatif peut être calculé (" + nom + ").");
            }
            String probleme = FormuleLaboratoire.erreurSyntaxe(calcul);
            if (probleme != null) throw erreur(HttpStatus.BAD_REQUEST, nom + " · " + probleme);
        }
        if (type == null) return new ReferenceLaboratoire(nom, unite, texteFacultatif(reference.norme(), 255),
                contexte, null, null, null, null, null, null, null, code, loinc, sexe, ageMin, ageMax, grossesse, valeurs,
                null, null, null);
        String source = texte(reference.source(), 180, "Indiquez la source ou la version de la procédure de référence.");
        if (type == ReferenceLaboratoire.TypeReference.QUALITATIVE) {
            String attendu = texte(reference.attendu(), 120, "Indiquez la réponse qualitative attendue.");
            if (valeurs != null && !List.of(valeurs.split("\\|")).contains(attendu)) {
                throw erreur(HttpStatus.BAD_REQUEST, "La réponse attendue doit figurer parmi les valeurs possibles (" + nom + ").");
            }
            return new ReferenceLaboratoire(nom, unite, null, contexte, type, null, null, null, null, attendu, source,
                    code, loinc, sexe, ageMin, ageMax, grossesse, valeurs, null, null, null);
        }
        BigDecimal bas = borne(reference.borneBasse());
        BigDecimal haut = borne(reference.borneHaute());
        BigDecimal critiqueBas = borne(reference.critiqueBasse());
        BigDecimal critiqueHaut = borne(reference.critiqueHaute());
        if ((bas == null && haut == null) || (bas != null && haut != null && bas.compareTo(haut) > 0)
                || (critiqueBas != null && (bas == null || critiqueBas.compareTo(bas) >= 0))
                || (critiqueHaut != null && (haut == null || critiqueHaut.compareTo(haut) <= 0))) {
            throw erreur(HttpStatus.BAD_REQUEST, "Vérifiez l’ordre des bornes et placez les seuils critiques hors de l’intervalle.");
        }
        return new ReferenceLaboratoire(nom, unite, null, contexte, type, format(bas), format(haut),
                format(critiqueBas), format(critiqueHaut), null, source, code, loinc, sexe, ageMin, ageMax, grossesse,
                null, calcul, decimales, delta);
    }

    private BigDecimal borne(String entree) {
        if (entree == null || entree.isBlank()) return null;
        BigDecimal valeur = ReferenceLaboratoire.decimal(entree.strip());
        if (valeur == null) throw erreur(HttpStatus.BAD_REQUEST, "Les bornes doivent être des nombres décimaux.");
        return valeur;
    }

    private String format(BigDecimal valeur) {
        return valeur == null ? null : valeur.stripTrailingZeros().toPlainString();
    }

    private String cle(String valeur) {
        return valeur.strip().toLowerCase(Locale.ROOT);
    }

    private String texteFacultatif(String valeur, int limite) {
        return valeur == null || valeur.isBlank() ? null : texte(valeur, limite, "Un champ dépasse la longueur autorisée.");
    }

    @Transactional
    public Vue annuler(int id, String motif, Long auteurId) {
        Analyse analyse = verrouiller(id);
        if (analyse.getEtape() == Etape.VALIDEE || analyse.getEtape() == Etape.ANNULEE) {
            throw erreur(HttpStatus.CONFLICT, "Cette demande est déjà terminée.");
        }
        analyse.setMotifAnnulation(texte(motif, 300, "Indiquez le motif d’annulation."));
        analyse.setEtape(Etape.ANNULEE);
        analyse.setEtat("Annulée");
        terminer(analyse, auteurId);
        facturation.retirerAnalyseAnnulee(analyse.getConsultation().getTicket().getId(), analyse.getId());
        return new Vue(analyse);
    }

    private Analyse verrouiller(int id) {
        return analyses.findForUpdateById(id).filter(a -> a.getEtape() != null)
                .orElseThrow(() -> erreur(HttpStatus.NOT_FOUND, "Demande introuvable."));
    }

    private void attendre(Analyse analyse, Etape etape) {
        if (analyse.getEtape() != etape) {
            throw erreur(HttpStatus.CONFLICT, "Actualisez la demande. Son état ne permet pas cette action.");
        }
    }

    private void verifierSaisie(Analyse analyse, Instant saisieAttendue) {
        if (saisieAttendue == null && analyse.getMesures().stream().anyMatch(m -> m.reference().typeReference() != null)) {
            throw erreur(HttpStatus.BAD_REQUEST, "Confirmez la version de la saisie examinée.");
        }
        if (saisieAttendue != null && !saisieAttendue.equals(analyse.getSaisiLe())) {
            throw erreur(HttpStatus.CONFLICT, "La saisie a changé depuis l’ouverture du résultat.");
        }
    }

    private void historiser(Analyse analyse, String action, Long auteur, String detail) {
        analyse.getJournal().add(new EvenementLaboratoire(action, Instant.now(), auteur, detail));
    }

    private void terminer(Analyse analyse, Long auteurId) {
        analyse.setTermineLe(Instant.now());
        analyse.setTerminePar(auteurId);
    }

    private String texte(String valeur, int limite, String message) {
        if (valeur == null || valeur.isBlank() || valeur.strip().length() > limite) {
            throw erreur(HttpStatus.BAD_REQUEST, message);
        }
        return valeur.strip();
    }

    private ResponseStatusException erreur(HttpStatus statut, String message) {
        return new ResponseStatusException(statut, message);
    }

    static boolean retard(Analyse analyse) {
        return (analyse.getEtape() == Etape.PRELEVEE || analyse.getEtape() == Etape.A_VALIDER)
                && analyse.getEcheance() != null && Instant.now().isAfter(analyse.getEcheance());
    }

    public record Vue(@Gestion.Clinique.Samake.Numerotation.Numerote(Gestion.Clinique.Samake.Numerotation.GenreNumero.ANALYSE) int id, int consultationId, Long ticketId, String patient, String examen, int typeId, Etape etape,
                      Long tarif, Instant preleveLe, Long prelevePar, Instant saisiLe, Long saisiPar,
                      String resultat, List<MesureLaboratoire> mesures, Instant termineLe, Long terminePar,
                      String motifAnnulation, String codeEchantillon, String natureEchantillon, Instant recuLe,
                      Integer versionRapport, List<EvenementLaboratoire> journal, Analyse.Priorite priorite,
                      Instant demandeLe, Integer delaiMinutes, Instant echeance, boolean enRetard, Boolean dansLesDelais,
                      String bilan, String renseignements, String echantillonAttendu, Long appareilId, String appareil,
                      String categorie, Boolean regle, String prescripteur) {
        public Vue(Analyse analyse) { this(analyse, null); }

        /** Même fiche, sans valeur saisie ni paramètre mesuré : ce qu'un prescripteur voit avant validation et paiement. */
        public Vue sansResultat() {
            return new Vue(id, consultationId, ticketId, patient, examen, typeId, etape, tarif, preleveLe, prelevePar, saisiLe, saisiPar,
                    null, List.of(), termineLe, terminePar, motifAnnulation, codeEchantillon, natureEchantillon, recuLe,
                    resultatVisible() ? versionRapport : null, journal, priorite, demandeLe, delaiMinutes, echeance, enRetard, dansLesDelais,
                    bilan, renseignements, echantillonAttendu, appareilId, appareil, categorie, regle, prescripteur);
        }

        private boolean resultatVisible() { return etape == Etape.VALIDEE && Boolean.TRUE.equals(regle); }

        /** regle : l’analyse est réglée à la caisse (null quand l’information n’a pas été calculée). */
        public Vue(Analyse analyse, Boolean regle) {
            this(analyse.getId(), analyse.getConsultation().getId(), analyse.getConsultation().getTicket().getId(),
                    analyse.getPatient().getPrenom() + " " + analyse.getPatient().getNom(),
                    analyse.getTypeAnalyse().getNom(), analyse.getTypeAnalyse().getId(), analyse.getEtape(), analyse.getTarifVisite(),
                    analyse.getPreleveLe(), analyse.getPrelevePar(), analyse.getSaisiLe(), analyse.getSaisiPar(),
                    analyse.getBrouillonResultat(), List.copyOf(analyse.getMesures()), analyse.getTermineLe(),
                    analyse.getTerminePar(), analyse.getMotifAnnulation(), analyse.getCodeEchantillon(),
                    analyse.getNatureEchantillon(), analyse.getRecuLe(), analyse.getVersionRapport(), List.copyOf(analyse.getJournal()),
                    analyse.getPriorite(), analyse.getDemandeLe(), analyse.getDelaiMinutes(), analyse.getEcheance(),
                    retard(analyse), analyse.getEtape() == Etape.VALIDEE && analyse.getEcheance() != null && analyse.getTermineLe() != null
                            ? !analyse.getTermineLe().isAfter(analyse.getEcheance()) : null,
                    analyse.getBilan(), analyse.getRenseignements(), analyse.getTypeAnalyse().getEchantillon(),
                    analyse.getAppareilId(), analyse.getAppareilId() == null ? null : analyse.getAppareilUtilise(),
                    analyse.getCategorieAnalyse() == null ? null : analyse.getCategorieAnalyse().getNom(), regle,
                    prescripteur(analyse.getUser()));
        }

        /** « Dr Prénom Nom » du médecin qui a demandé l'examen, ou le nom du compte. */
        private static String prescripteur(Utilisateur u) {
            if (u == null) return null;
            String nom = ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).trim();
            if (nom.isEmpty()) nom = u.getUsername();
            return u.getRoleType() != null && "MEDECIN".equals(u.getRoleType().getNom()) ? "Dr " + nom : nom;
        }
    }
}
