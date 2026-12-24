package Gestion.Clinique.Samake.Depense;

import Gestion.Clinique.Samake.Depense.CategorieDepense.Groupe;
import Gestion.Clinique.Samake.Depense.Depense.ModePaiement;
import Gestion.Clinique.Samake.Depense.Depense.Statut;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.Structure;
import Gestion.Clinique.Samake.Model.Utilisateur;
import Gestion.Clinique.Samake.Service.StructureAccess;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Dépenses de la structure : saisie avec pièce justificative, validation par la direction au-delà d'un seuil,
 * paiement tracé (qui, quand, comment), charges mensuelles récurrentes, budgets par catégorie et résultat recettes − dépenses.
 */
@Service
@Transactional
public class DepenseService {
    static final int TAILLE_MAX = 5 * 1024 * 1024;
    static final long MONTANT_MAX = 10_000_000_000L;
    /** Centres de coût proposés ; GENERAL pour ce qui concerne toute la structure. */
    public static final List<String> SERVICES = List.of("GENERAL", "ADMINISTRATION", "ACCUEIL", "CONSULTATIONS", "LABORATOIRE", "PHARMACIE",
        "HOSPITALISATION", "SOINS", "MATERNITE", "REEDUCATION");

    private final DepenseRepository depenses;
    private final CategorieDepenseRepository categories;
    private final FournisseurDepenseRepository fournisseurs;
    private final DepenseRecurrenteRepository recurrentes;
    private final JustificatifDepenseRepository justificatifs;
    private final ParametreDepenseRepository parametres;
    private final Recettes recettes;
    private final StructureAccess structures;

    DepenseService(DepenseRepository depenses, CategorieDepenseRepository categories, FournisseurDepenseRepository fournisseurs, DepenseRecurrenteRepository recurrentes,
                   JustificatifDepenseRepository justificatifs, ParametreDepenseRepository parametres, Recettes recettes, StructureAccess structures) {
        this.depenses = depenses;
        this.categories = categories;
        this.fournisseurs = fournisseurs;
        this.recurrentes = recurrentes;
        this.justificatifs = justificatifs;
        this.parametres = parametres;
        this.recettes = recettes;
        this.structures = structures;
    }

    // ---------- Vues et demandes ----------

    public record VueCategorie(Long id, String libelle, String compte, Groupe groupe, String groupeLibelle, long budgetMensuel, boolean actif) {}
    public record VueFournisseur(Long id, String nom, String telephone, String adresse, String nif, String comptePaiement, String note, boolean actif) {}
    public record VueDepense(Long id, String numero, LocalDate dateDepense, Long categorieId, String categorie, String compte, Long fournisseurId,
                             String fournisseur, String beneficiaire, String libelle, long montant, String service, String pieceReference,
                             String note, Statut statut, Long demandeurId, String demandeurNom, Instant creeLe, String valideParNom, Instant valideLe,
                             String motifRejet, String payeParNom, Instant payeLe, ModePaiement modePaiement, String referencePaiement,
                             Instant annuleLe, String motifAnnulation, String periode, String justificatifNom, boolean validationOffice) {}
    public record VueRecurrente(Long id, String libelle, Long categorieId, String categorie, Long fournisseurId, String fournisseur, long montant,
                                String service, int jour, boolean actif, String dernierePeriode, boolean aEnregistrer) {}
    public record Pagee(List<VueDepense> elements, long total, int page, int pages, long montantTotal) {}
    public record Parametres(Long seuilValidation) {}

    public record DemandeCategorie(String libelle, String compte, Groupe groupe, Long budgetMensuel, Boolean actif) {}
    public record DemandeFournisseur(String nom, String telephone, String adresse, String nif, String comptePaiement, String note, Boolean actif) {}
    public record DemandeDepense(LocalDate dateDepense, Long categorieId, Long fournisseurId, String beneficiaire, String libelle, Long montant,
                                 String service, String pieceReference, String note) {}
    public record DemandePaiement(ModePaiement mode, String reference) {}
    public record Motif(String motif) {}
    public record DemandeRecurrente(String libelle, Long categorieId, Long fournisseurId, Long montant, String service, Integer jour, Boolean actif) {}

    public record LigneCategorie(Long id, String libelle, String compte, String groupe, long montant, long budget, Integer consommation) {}
    public record LigneMontant(String cle, long montant) {}
    public record Mois(String mois, long recettes, long depenses) {}
    public record Tresorerie(LocalDate jour, long encaisseEspeces, long depenseEspeces, long solde) {}
    public record TableauDeBord(String mois, long paye, long engage, long aValider, int nombreAValider, long montantAValider,
                                int nombreAPayer, long montantAPayer, long recettes, long resultat, long budgetTotal,
                                List<LigneCategorie> parCategorie, List<LigneMontant> parService, List<LigneMontant> parMode,
                                List<Mois> douzeMois, Tresorerie tresorerie, int recurrentesAEnregistrer) {}

    // ---------- Paramètres ----------

    public Parametres parametres() { return new Parametres(parametre().getSeuilValidation()); }

    public Parametres fixerParametres(Parametres demande) {
        if (demande == null || demande.seuilValidation() == null) throw requete("Indiquez le seuil de validation (0 : toutes les dépenses sont à valider).");
        long seuil = demande.seuilValidation();
        if (seuil < 0 || seuil > MONTANT_MAX) throw requete("Seuil invalide.");
        parametre().fixer(seuil);
        return new Parametres(seuil);
    }

    private ParametreDepense parametre() {
        return parametres.findFirstByOrderByIdAsc().orElseGet(() -> parametres.save(new ParametreDepense(0)));
    }

    private long seuil() { return parametres.findFirstByOrderByIdAsc().map(ParametreDepense::getSeuilValidation).orElse(0L); }

    // ---------- Catégories ----------

    public List<VueCategorie> categories() {
        initialiserCategories();
        return categories.findAllByOrderByGroupeAscLibelleAsc().stream().map(DepenseService::vue).toList();
    }

    public VueCategorie creerCategorie(DemandeCategorie d) {
        String libelle = texte(d.libelle(), 100, "Nom de la catégorie requis (100 caractères au plus).", true);
        if (categories.existsByLibelleIgnoreCase(libelle)) throw conflit("Cette catégorie existe déjà.");
        return vue(categories.save(new CategorieDepense(libelle, texte(d.compte(), 12, "Compte trop long.", false),
            d.groupe() == null ? Groupe.AUTRE : d.groupe(), budget(d.budgetMensuel()))));
    }

    public VueCategorie modifierCategorie(Long id, DemandeCategorie d) {
        CategorieDepense c = categorie(id);
        String libelle = texte(d.libelle(), 100, "Nom de la catégorie requis (100 caractères au plus).", true);
        if (!libelle.equalsIgnoreCase(c.getLibelle()) && categories.existsByLibelleIgnoreCase(libelle)) throw conflit("Cette catégorie existe déjà.");
        c.modifier(libelle, texte(d.compte(), 12, "Compte trop long.", false), d.groupe() == null ? c.getGroupe() : d.groupe(),
            budget(d.budgetMensuel()), d.actif() == null || d.actif());
        return vue(c);
    }

    /**
     * Plan de charges de départ, inspiré du plan comptable SYSCOHADA et adapté à la structure : un cabinet n'a pas
     * les mêmes charges qu'une pharmacie, un laboratoire, une maternité ou un hôpital. Tout reste modifiable.
     */
    void initialiserCategories() {
        if (categories.count() > 0) return;
        Structure s = structures.current();
        String type = normaliser(s.getTypeStructure());
        List<CategorieDepense> liste = new ArrayList<>(List.of(
            new CategorieDepense("Loyer et charges locatives", "6222", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Électricité", "6052", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Eau", "6051", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Carburant et groupe électrogène", "6053", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Téléphone et internet", "628", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Fournitures de bureau et imprimés", "6055", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Produits d'entretien et hygiène", "6054", Groupe.FONCTIONNEMENT, 0),
            new CategorieDepense("Consommables médicaux", "6022", Groupe.ACHATS, 0),
            new CategorieDepense("Salaires et primes", "661", Groupe.PERSONNEL, 0),
            new CategorieDepense("Charges sociales (INPS, AMO)", "664", Groupe.PERSONNEL, 0),
            new CategorieDepense("Prestataires et vacataires", "6372", Groupe.PERSONNEL, 0),
            new CategorieDepense("Formation du personnel", "633", Groupe.PERSONNEL, 0),
            new CategorieDepense("Entretien et réparations des locaux", "624", Groupe.EQUIPEMENT, 0),
            new CategorieDepense("Maintenance du matériel médical", "6243", Groupe.EQUIPEMENT, 0),
            new CategorieDepense("Achat de petit matériel", "6056", Groupe.EQUIPEMENT, 0),
            new CategorieDepense("Gardiennage et sécurité", "6378", Groupe.SERVICES, 0),
            new CategorieDepense("Gestion des déchets médicaux", "6379", Groupe.SERVICES, 0),
            new CategorieDepense("Transport et déplacements", "618", Groupe.SERVICES, 0),
            new CategorieDepense("Assurances", "625", Groupe.SERVICES, 0),
            new CategorieDepense("Honoraires (comptable, avocat…)", "632", Groupe.SERVICES, 0),
            new CategorieDepense("Logiciels et abonnements", "634", Groupe.SERVICES, 0),
            new CategorieDepense("Impôts, taxes et patente", "64", Groupe.IMPOTS, 0),
            new CategorieDepense("Frais bancaires et Mobile Money", "631", Groupe.FINANCIER, 0),
            new CategorieDepense("Intérêts d'emprunt", "671", Groupe.FINANCIER, 0),
            new CategorieDepense("Divers", "658", Groupe.AUTRE, 0)));
        boolean labo = s.moduleActif(ModuleStructure.LABORATOIRE) || type.contains("laboratoire");
        boolean pharmacie = s.moduleActif(ModuleStructure.PHARMACIE) || type.contains("pharmacie");
        boolean lits = s.moduleActif(ModuleStructure.HOSPITALISATION) || type.contains("hopital") || type.contains("clinique");
        if (pharmacie) liste.add(new CategorieDepense("Achat de médicaments", "6011", Groupe.ACHATS, 0));
        if (labo) {
            liste.add(new CategorieDepense("Réactifs et consommables de laboratoire", "6021", Groupe.ACHATS, 0));
            liste.add(new CategorieDepense("Contrôle qualité et étalonnage", "6248", Groupe.EQUIPEMENT, 0));
        }
        if (lits) {
            liste.add(new CategorieDepense("Alimentation des malades", "6023", Groupe.ACHATS, 0));
            liste.add(new CategorieDepense("Linge et blanchisserie", "6058", Groupe.SERVICES, 0));
            liste.add(new CategorieDepense("Oxygène et gaz médicaux", "6024", Groupe.ACHATS, 0));
        }
        if (s.moduleActif(ModuleStructure.MATERNITE)) liste.add(new CategorieDepense("Kits d'accouchement et produits de maternité", "6025", Groupe.ACHATS, 0));
        if (s.moduleActif(ModuleStructure.REEDUCATION)) liste.add(new CategorieDepense("Matériel de rééducation", "6057", Groupe.EQUIPEMENT, 0));
        if (type.contains("cabinet")) liste.add(new CategorieDepense("Instruments de consultation", "6059", Groupe.EQUIPEMENT, 0));
        categories.saveAll(liste);
    }

    // ---------- Fournisseurs ----------

    public List<VueFournisseur> fournisseurs() { return fournisseurs.findAllByOrderByNomAsc().stream().map(DepenseService::vue).toList(); }

    public VueFournisseur creerFournisseur(DemandeFournisseur d) {
        Fournisseur f = new Fournisseur(texte(d.nom(), 120, "Nom du fournisseur requis.", true));
        remplir(f, d);
        return vue(fournisseurs.save(f));
    }

    public VueFournisseur modifierFournisseur(Long id, DemandeFournisseur d) {
        Fournisseur f = fournisseurs.findById(id).orElseThrow(() -> introuvable("Fournisseur introuvable."));
        remplir(f, d);
        return vue(f);
    }

    private static void remplir(Fournisseur f, DemandeFournisseur d) {
        f.modifier(texte(d.nom(), 120, "Nom du fournisseur requis.", true), texte(d.telephone(), 30, "Téléphone trop long.", false),
            texte(d.adresse(), 160, "Adresse trop longue.", false), texte(d.nif(), 40, "NIF trop long.", false),
            texte(d.comptePaiement(), 80, "Compte de paiement trop long.", false), texte(d.note(), 300, "Note trop longue.", false),
            d.actif() == null || d.actif());
    }

    // ---------- Dépenses ----------

    @Transactional(readOnly = true)
    public Pagee rechercher(Statut statut, Long categorie, String service, LocalDate du, LocalDate au, String recherche, int page, int taille) {
        LocalDate fin = au == null ? LocalDate.now(Recettes.BAMAKO) : au;
        LocalDate debut = du == null ? fin.withDayOfMonth(1) : du;
        if (debut.isAfter(fin)) throw requete("La date de début est après la date de fin.");
        String motif = "%" + (recherche == null ? "" : recherche.trim().toLowerCase(Locale.ROOT)) + "%";
        String svc = service == null || service.isBlank() ? null : service;
        int t = Math.min(Math.max(taille, 1), 500);
        Page<Depense> p = depenses.rechercher(statut, categorie, svc, debut, fin, motif, PageRequest.of(Math.max(page, 0), t));
        long montant = depenses.montant(statut, categorie, svc, debut, fin, motif);
        long seuil = seuil();
        return new Pagee(p.getContent().stream().map(d -> vue(d, seuil)).toList(), p.getTotalElements(), p.getNumber(), p.getTotalPages(), montant);
    }

    @Transactional(readOnly = true)
    public List<VueDepense> parStatut(Statut statut) {
        long seuil = seuil();
        return depenses.parStatuts(List.of(statut)).stream().map(d -> vue(d, seuil)).toList();
    }

    @Transactional(readOnly = true)
    public VueDepense detail(Long id) { return vue(depense(id), seuil()); }

    /** Enregistre une dépense ; sous le seuil fixé par la direction, elle est validée d'office et part directement au paiement. */
    public VueDepense creer(DemandeDepense d, Utilisateur auteur) {
        Depense depense = new Depense(auteur.getId(), nom(auteur));
        renseigner(depense, d);
        depenses.save(depense);
        validerOffice(depense);
        return vue(depense, seuil());
    }

    public VueDepense modifier(Long id, DemandeDepense d, Utilisateur auteur, boolean direction) {
        Depense depense = aModifier(id);
        boolean modifiable = depense.getStatut() == Statut.A_VALIDER || depense.getStatut() == Statut.REJETEE
            || (depense.getStatut() == Statut.VALIDEE && direction);
        if (!modifiable) throw conflit("Une dépense payée ou annulée ne se modifie plus.");
        if (!direction && !Objects.equals(depense.getDemandeurId(), auteur.getId()))
            throw interdit("Seul le demandeur ou la direction peut modifier cette dépense.");
        renseigner(depense, d);
        depense.soumettre();
        validerOffice(depense);
        return vue(depense, seuil());
    }

    private void validerOffice(Depense depense) {
        long seuil = seuil();
        if (seuil > 0 && depense.getMontant() <= seuil) depense.valider(null, "Validée d'office (sous le seuil)");
    }

    public VueDepense valider(Long id, Utilisateur auteur) {
        Depense d = aModifier(id);
        if (d.getStatut() != Statut.A_VALIDER) throw conflit("Cette dépense n'est pas en attente de validation.");
        controlerSeparation(d, auteur, "valider");
        d.valider(auteur.getId(), nom(auteur));
        return vue(d, seuil());
    }

    public VueDepense rejeter(Long id, Motif motif, Utilisateur auteur) {
        Depense d = aModifier(id);
        if (d.getStatut() != Statut.A_VALIDER && d.getStatut() != Statut.VALIDEE) throw conflit("Cette dépense ne peut plus être rejetée.");
        controlerSeparation(d, auteur, "rejeter");
        d.rejeter(auteur.getId(), nom(auteur), texte(motif == null ? null : motif.motif(), 300, "Indiquez le motif du rejet.", true));
        return vue(d, seuil());
    }

    public VueDepense payer(Long id, DemandePaiement demande, Utilisateur auteur) {
        Depense d = aModifier(id);
        if (d.getStatut() == Statut.A_VALIDER) throw conflit("Cette dépense doit d'abord être validée par la direction.");
        if (d.getStatut() != Statut.VALIDEE) throw conflit("Cette dépense n'est pas à payer.");
        if (demande == null || demande.mode() == null) throw requete("Choisissez le mode de paiement.");
        String reference = texte(demande.reference(), 80, "Référence trop longue.", false);
        if (demande.mode() != ModePaiement.ESPECES && reference == null)
            throw requete("Indiquez la référence du paiement (n° de chèque, de virement ou de transaction).");
        d.payer(auteur.getId(), nom(auteur), demande.mode(), reference);
        return vue(d, seuil());
    }

    public VueDepense annuler(Long id, Motif motif, boolean admin) {
        Depense d = aModifier(id);
        if (d.getStatut() == Statut.ANNULEE) throw conflit("Cette dépense est déjà annulée.");
        if (d.getStatut() == Statut.PAYEE && !admin) throw interdit("Seul l'administrateur annule une dépense déjà payée.");
        d.annuler(texte(motif == null ? null : motif.motif(), 300, "Indiquez le motif de l'annulation.", true));
        return vue(d, seuil());
    }

    /** On ne valide pas sa propre dépense, sauf l'administrateur (petite structure où il décide seul). */
    private static void controlerSeparation(Depense d, Utilisateur auteur, String verbe) {
        if (!estAdmin(auteur) && Objects.equals(d.getDemandeurId(), auteur.getId()))
            throw interdit("Vous ne pouvez pas " + verbe + " une dépense que vous avez saisie vous-même.");
    }

    static boolean estAdmin(Utilisateur u) { return u.getRoleType() != null && "ADMIN".equals(u.getRoleType().getNom()); }

    private void renseigner(Depense depense, DemandeDepense d) {
        if (d == null) throw requete("Dépense vide.");
        LocalDate aujourdhui = LocalDate.now(Recettes.BAMAKO);
        LocalDate date = d.dateDepense() == null ? aujourdhui : d.dateDepense();
        if (date.isAfter(aujourdhui.plusDays(1))) throw requete("La date de la dépense est dans le futur.");
        if (d.categorieId() == null) throw requete("Choisissez la catégorie.");
        CategorieDepense categorie = categorie(d.categorieId());
        Fournisseur fournisseur = d.fournisseurId() == null ? null
            : fournisseurs.findById(d.fournisseurId()).orElseThrow(() -> introuvable("Fournisseur introuvable."));
        long montant = d.montant() == null ? 0 : d.montant();
        if (montant <= 0 || montant > MONTANT_MAX) throw requete("Indiquez un montant supérieur à 0.");
        depense.renseigner(date, categorie, fournisseur, texte(d.beneficiaire(), 120, "Bénéficiaire trop long.", false),
            texte(d.libelle(), 200, "Indiquez l'objet de la dépense.", true), montant, service(d.service()),
            texte(d.pieceReference(), 60, "Référence de facture trop longue.", false), texte(d.note(), 500, "Note trop longue.", false));
    }

    // ---------- Pièce justificative ----------

    public VueDepense joindre(Long id, MultipartFile fichier, Utilisateur auteur, boolean direction) {
        Depense d = aModifier(id);
        if (d.getStatut() == Statut.ANNULEE) throw conflit("Cette dépense est annulée.");
        if (!direction && !Objects.equals(d.getDemandeurId(), auteur.getId()) && d.getStatut() != Statut.VALIDEE && d.getStatut() != Statut.PAYEE)
            throw interdit("Seul le demandeur ou la direction peut joindre la pièce.");
        if (fichier == null || fichier.isEmpty()) throw requete("Joignez la facture ou le reçu (photo ou PDF).");
        if (fichier.getSize() > TAILLE_MAX) throw requete("Fichier trop lourd : 5 Mo maximum.");
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw requete("Fichier illisible.");
        }
        String type = typeReel(contenu);
        if (type == null) throw requete("Format non accepté : envoyez une photo (JPEG, PNG, WebP) ou un PDF.");
        String nomFichier = fichier.getOriginalFilename() == null ? "piece" : fichier.getOriginalFilename().replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_");
        if (nomFichier.isBlank()) nomFichier = "piece";
        if (nomFichier.length() > 160) nomFichier = nomFichier.substring(nomFichier.length() - 160);
        justificatifs.findById(d.getId()).ifPresentOrElse(j -> j.remplacer(contenu), () -> justificatifs.save(new JustificatifDepense(d.getId(), contenu)));
        d.joindre(nomFichier, type);
        return vue(d, seuil());
    }

    public record Fichier(String nom, String type, byte[] contenu) {}

    @Transactional(readOnly = true)
    public Fichier justificatif(Long id) {
        Depense d = depense(id);
        if (d.getJustificatifNom() == null) throw introuvable("Aucune pièce jointe.");
        byte[] contenu = justificatifs.findById(id).map(JustificatifDepense::getContenu).orElseThrow(() -> introuvable("Aucune pièce jointe."));
        return new Fichier(d.getJustificatifNom(), d.getJustificatifType(), contenu);
    }

    static String typeReel(byte[] b) {
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P')
            return "image/webp";
        return null;
    }

    // ---------- Charges récurrentes ----------

    public List<VueRecurrente> recurrentes() {
        String periode = YearMonth.now(Recettes.BAMAKO).toString();
        int jour = LocalDate.now(Recettes.BAMAKO).getDayOfMonth();
        return recurrentes.findAllByOrderByJourAscLibelleAsc().stream().map(r -> vue(r, periode, jour)).toList();
    }

    public VueRecurrente creerRecurrente(DemandeRecurrente d) {
        DepenseRecurrente r = new DepenseRecurrente(texte(d.libelle(), 200, "Indiquez l'objet de la charge.", true));
        remplir(r, d);
        return vue(recurrentes.save(r), YearMonth.now(Recettes.BAMAKO).toString(), LocalDate.now(Recettes.BAMAKO).getDayOfMonth());
    }

    public VueRecurrente modifierRecurrente(Long id, DemandeRecurrente d) {
        DepenseRecurrente r = recurrentes.findById(id).orElseThrow(() -> introuvable("Charge introuvable."));
        remplir(r, d);
        return vue(r, YearMonth.now(Recettes.BAMAKO).toString(), LocalDate.now(Recettes.BAMAKO).getDayOfMonth());
    }

    private void remplir(DepenseRecurrente r, DemandeRecurrente d) {
        if (d.categorieId() == null) throw requete("Choisissez la catégorie.");
        long montant = d.montant() == null ? 0 : d.montant();
        if (montant <= 0 || montant > MONTANT_MAX) throw requete("Indiquez un montant supérieur à 0.");
        int jour = d.jour() == null ? 1 : d.jour();
        if (jour < 1 || jour > 28) throw requete("Le jour d'échéance va de 1 à 28.");
        Fournisseur f = d.fournisseurId() == null ? null : fournisseurs.findById(d.fournisseurId()).orElseThrow(() -> introuvable("Fournisseur introuvable."));
        r.modifier(texte(d.libelle(), 200, "Indiquez l'objet de la charge.", true), categorie(d.categorieId()), f, montant, service(d.service()), jour,
            d.actif() == null || d.actif());
    }

    /** Enregistre la charge du mois en cours (une seule fois par mois) : elle suit ensuite le circuit normal. */
    public VueDepense enregistrerRecurrente(Long id, Utilisateur auteur) {
        DepenseRecurrente r = recurrentes.verrouiller(id).orElseThrow(() -> introuvable("Charge introuvable."));
        if (!r.isActif()) throw conflit("Cette charge est suspendue.");
        YearMonth mois = YearMonth.now(Recettes.BAMAKO);
        String periode = mois.toString();
        if (depenses.existsByRecurrenceIdAndPeriode(r.getId(), periode)) throw conflit("Cette charge est déjà enregistrée pour ce mois.");
        Depense d = new Depense(auteur.getId(), nom(auteur));
        d.renseigner(LocalDate.now(Recettes.BAMAKO), r.getCategorie(), r.getFournisseur(), null,
            r.getLibelle() + " – " + mois.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.FRENCH) + " " + mois.getYear(),
            r.getMontant(), r.getService(), null, null);
        d.recurrence(r.getId(), periode);
        depenses.save(d);
        r.enregistree(periode);
        validerOffice(d);
        return vue(d, seuil());
    }

    // ---------- Tableau de bord ----------

    @Transactional(readOnly = true)
    public TableauDeBord tableau(YearMonth mois) {
        YearMonth m = mois == null ? YearMonth.now(Recettes.BAMAKO) : mois;
        LocalDate du = m.atDay(1), au = m.atEndOfMonth();
        List<Depense> duMois = depenses.periode(List.of(Statut.A_VALIDER, Statut.VALIDEE, Statut.PAYEE), du, au);
        long paye = somme(duMois, Statut.PAYEE), engage = somme(duMois, Statut.VALIDEE), aValider = somme(duMois, Statut.A_VALIDER);
        List<Depense> enAttente = depenses.parStatuts(List.of(Statut.A_VALIDER));
        List<Depense> aPayer = depenses.parStatuts(List.of(Statut.VALIDEE));

        Map<Long, Long> parCategorie = new HashMap<>();
        duMois.stream().filter(d -> d.getStatut() != Statut.A_VALIDER)
            .forEach(d -> parCategorie.merge(d.getCategorie().getId(), d.getMontant(), Long::sum));
        long budgetTotal = 0;
        List<LigneCategorie> lignes = new ArrayList<>();
        for (CategorieDepense c : categories.findAllByOrderByGroupeAscLibelleAsc()) {
            long montant = parCategorie.getOrDefault(c.getId(), 0L);
            if (c.isActif()) budgetTotal += c.getBudgetMensuel();
            if (montant == 0 && (c.getBudgetMensuel() == 0 || !c.isActif())) continue;
            Integer conso = c.getBudgetMensuel() > 0 ? (int) Math.round(montant * 100.0 / c.getBudgetMensuel()) : null;
            lignes.add(new LigneCategorie(c.getId(), c.getLibelle(), c.getCompte(), c.getGroupe().libelle, montant, c.getBudgetMensuel(), conso));
        }
        lignes.sort(Comparator.comparingLong(LigneCategorie::montant).reversed());

        List<LigneMontant> parService = duMois.stream().filter(d -> d.getStatut() != Statut.A_VALIDER)
            .collect(Collectors.groupingBy(Depense::getService, Collectors.summingLong(Depense::getMontant)))
            .entrySet().stream().map(e -> new LigneMontant(e.getKey(), e.getValue()))
            .sorted(Comparator.comparingLong(LigneMontant::montant).reversed()).toList();
        List<LigneMontant> parMode = duMois.stream().filter(d -> d.getStatut() == Statut.PAYEE)
            .collect(Collectors.groupingBy(d -> d.getModePaiement().name(), Collectors.summingLong(Depense::getMontant)))
            .entrySet().stream().map(e -> new LigneMontant(e.getKey(), e.getValue()))
            .sorted(Comparator.comparingLong(LigneMontant::montant).reversed()).toList();

        YearMonth premier = m.minusMonths(11);
        Map<YearMonth, Long> recettesMois = new HashMap<>();
        recettes.parJour(premier.atDay(1), au).forEach((j, v) -> recettesMois.merge(YearMonth.from(j), v, Long::sum));
        Map<YearMonth, Long> depensesMois = new HashMap<>();
        depenses.periode(List.of(Statut.VALIDEE, Statut.PAYEE), premier.atDay(1), au)
            .forEach(d -> depensesMois.merge(YearMonth.from(d.getDateDepense()), d.getMontant(), Long::sum));
        List<Mois> douze = new ArrayList<>();
        for (YearMonth x = premier; !x.isAfter(m); x = x.plusMonths(1))
            douze.add(new Mois(x.toString(), recettesMois.getOrDefault(x, 0L), depensesMois.getOrDefault(x, 0L)));
        long recettesDuMois = recettesMois.getOrDefault(m, 0L);

        LocalDate aujourdhui = LocalDate.now(Recettes.BAMAKO);
        long encaisseEspeces = recettes.especesDuJour(aujourdhui);
        long depenseEspeces = depenses.payeesEntre(aujourdhui.atStartOfDay(Recettes.BAMAKO).toInstant(),
                aujourdhui.plusDays(1).atStartOfDay(Recettes.BAMAKO).toInstant()).stream()
            .filter(d -> d.getModePaiement() == ModePaiement.ESPECES).mapToLong(Depense::getMontant).sum();

        int recurrentesDues = (int) recurrentes().stream().filter(VueRecurrente::aEnregistrer).count();

        return new TableauDeBord(m.toString(), paye, engage, aValider, enAttente.size(), enAttente.stream().mapToLong(Depense::getMontant).sum(),
            aPayer.size(), aPayer.stream().mapToLong(Depense::getMontant).sum(), recettesDuMois, recettesDuMois - paye - engage, budgetTotal,
            lignes, parService, parMode, douze, new Tresorerie(aujourdhui, encaisseEspeces, depenseEspeces, encaisseEspeces - depenseEspeces),
            recurrentesDues);
    }

    private static long somme(List<Depense> liste, Statut statut) {
        return liste.stream().filter(d -> d.getStatut() == statut).mapToLong(Depense::getMontant).sum();
    }

    // ---------- Outils ----------

    private Depense depense(Long id) { return depenses.findById(id).orElseThrow(() -> introuvable("Dépense introuvable.")); }

    /** Une dépense change une décision à la fois : validée, rejetée ou payée, jamais deux fois au même instant. */
    private Depense aModifier(Long id) { return depenses.verrouiller(id).orElseThrow(() -> introuvable("Dépense introuvable.")); }

    private CategorieDepense categorie(Long id) { return categories.findById(id).orElseThrow(() -> introuvable("Catégorie introuvable.")); }

    private static long budget(Long valeur) {
        long b = valeur == null ? 0 : valeur;
        if (b < 0 || b > MONTANT_MAX) throw requete("Budget invalide.");
        return b;
    }

    private static String service(String valeur) {
        String s = valeur == null || valeur.isBlank() ? "GENERAL" : valeur.trim().toUpperCase(Locale.ROOT);
        if (!SERVICES.contains(s)) throw requete("Service inconnu.");
        return s;
    }

    static String nom(Utilisateur u) {
        return ((u.getPrenom() == null ? "" : u.getPrenom()) + " " + (u.getNom() == null ? "" : u.getNom())).strip();
    }

    private static String normaliser(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String texte(String valeur, int max, String message, boolean requis) {
        String v = valeur == null ? "" : valeur.trim();
        if (v.isEmpty()) {
            if (requis) throw requete(message);
            return null;
        }
        if (v.length() > max) throw requete(message);
        return v;
    }

    private static ResponseStatusException requete(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private static ResponseStatusException conflit(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private static ResponseStatusException introuvable(String m) { return new ResponseStatusException(HttpStatus.NOT_FOUND, m); }
    private static ResponseStatusException interdit(String m) { return new ResponseStatusException(HttpStatus.FORBIDDEN, m); }

    private static VueCategorie vue(CategorieDepense c) {
        return new VueCategorie(c.getId(), c.getLibelle(), c.getCompte(), c.getGroupe(), c.getGroupe().libelle, c.getBudgetMensuel(), c.isActif());
    }

    private static VueFournisseur vue(Fournisseur f) {
        return new VueFournisseur(f.getId(), f.getNom(), f.getTelephone(), f.getAdresse(), f.getNif(), f.getComptePaiement(), f.getNote(), f.isActif());
    }

    private static VueDepense vue(Depense d, long seuil) {
        return new VueDepense(d.getId(), d.numero(), d.getDateDepense(), d.getCategorie().getId(), d.getCategorie().getLibelle(),
            d.getCategorie().getCompte(), d.getFournisseur() == null ? null : d.getFournisseur().getId(),
            d.getFournisseur() == null ? null : d.getFournisseur().getNom(), d.getBeneficiaire(), d.getLibelle(), d.getMontant(), d.getService(),
            d.getPieceReference(), d.getNote(), d.getStatut(), d.getDemandeurId(), d.getDemandeurNom(), d.getCreeLe(), d.getValideParNom(),
            d.getValideLe(), d.getMotifRejet(), d.getPayeParNom(), d.getPayeLe(), d.getModePaiement(), d.getReferencePaiement(), d.getAnnuleLe(),
            d.getMotifAnnulation(), d.getPeriode(), d.getJustificatifNom(), d.getValideLe() != null && d.getValidePar() == null);
    }

    private static VueRecurrente vue(DepenseRecurrente r, String periode, int jour) {
        boolean due = r.isActif() && !periode.equals(r.getDernierePeriode()) && jour >= r.getJour();
        return new VueRecurrente(r.getId(), r.getLibelle(), r.getCategorie().getId(), r.getCategorie().getLibelle(),
            r.getFournisseur() == null ? null : r.getFournisseur().getId(), r.getFournisseur() == null ? null : r.getFournisseur().getNom(),
            r.getMontant(), r.getService(), r.getJour(), r.isActif(), r.getDernierePeriode(), due);
    }
}
