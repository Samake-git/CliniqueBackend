package Gestion.Clinique.Samake.Abonnement;

import Gestion.Clinique.Samake.Model.Structure;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Paiements déclarés par les structures (référence + justificatif) et leur vérification par Keneyaso.
 * Une facture n'a qu'une déclaration à vérifier à la fois ; la validation enregistre le règlement et règle la facture.
 */
@Service
public class DeclarationPaiementService {
    /** 5 Mo : une photo de reçu ou un PDF de virement. */
    static final int TAILLE_MAX = 5 * 1024 * 1024;
    private static final Logger LOG = LoggerFactory.getLogger(DeclarationPaiementService.class);

    private final DeclarationPaiementRepository declarations;
    private final JustificatifPaiementRepository fichiers;
    private final MoyenPaiementKeneyasoRepository moyens;
    private final FactureAbonnementRepository factures;
    private final PaiementAbonnementRepository paiements;
    private final PaiementAbonnementService reglements;
    private final AbonnementService abonnements;
    private final NotificationAbonnement notifications;
    private final TransactionTemplate transaction;

    public DeclarationPaiementService(DeclarationPaiementRepository declarations, JustificatifPaiementRepository fichiers,
                                      MoyenPaiementKeneyasoRepository moyens,
                                      FactureAbonnementRepository factures, PaiementAbonnementRepository paiements,
                                      PaiementAbonnementService reglements, AbonnementService abonnements,
                                      NotificationAbonnement notifications, PlatformTransactionManager transactions) {
        this.declarations = declarations;
        this.fichiers = fichiers;
        this.moyens = moyens;
        this.factures = factures;
        this.paiements = paiements;
        this.reglements = reglements;
        this.abonnements = abonnements;
        this.notifications = notifications;
        this.transaction = new TransactionTemplate(transactions);
    }

    // ------------------------------------------------------------------ moyens de paiement

    public List<Vues.MoyenPaiement> moyensActifs() {
        return moyens.findByActifTrueOrderByOrdreAscIdAsc().stream().map(DeclarationPaiementService::vue).toList();
    }

    public List<Vues.MoyenPaiement> tousLesMoyens() {
        return moyens.findAllByOrderByOrdreAscIdAsc().stream().map(DeclarationPaiementService::vue).toList();
    }

    public Vues.MoyenPaiement enregistrerMoyen(Long id, Vues.MoyenPaiement demande) {
        if (demande == null || demande.type() == null) throw requete("Type de moyen de paiement requis.");
        String libelle = texte(demande.libelle(), 80, "Nom du moyen de paiement requis (80 caractères maximum).", true);
        String instructions = texte(demande.instructions(), 2000, "Procédure requise (2000 caractères maximum).", true);
        MoyenPaiementKeneyaso moyen = id == null ? new MoyenPaiementKeneyaso()
            : moyens.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moyen de paiement introuvable."));
        moyen.setType(demande.type());
        moyen.setLibelle(libelle);
        moyen.setTitulaire(texte(demande.titulaire(), 120, "Bénéficiaire trop long (120 caractères maximum).", false));
        moyen.setNumero(texte(demande.numero(), 120, "Numéro ou compte trop long (120 caractères maximum).", false));
        moyen.setInstructions(instructions);
        moyen.setActif(demande.actif());
        moyen.setOrdre(demande.ordre());
        return vue(moyens.save(moyen));
    }

    // ------------------------------------------------------------------ déclaration par la structure

    public Vues.Declaration declarer(long structureId, long factureId, long moyenId, String reference, String commentaire,
                                     MultipartFile fichier, String auteur) {
        String ref = texte(reference, 120, "Référence du paiement requise (120 caractères maximum).", true);
        String note = texte(commentaire, 500, "Commentaire trop long (500 caractères maximum).", false);
        Justificatif justificatif = lire(fichier);
        long id = transaction.execute(statut -> {
            FactureAbonnement facture = factures.verrouiller(factureId)
                .filter(f -> f.getStructureId().equals(structureId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
            if (!facture.ouverte()) throw AbonnementService.conflit("Cette facture n’est plus à régler.");
            if (declarations.existsByFactureIdAndStatut(factureId, DeclarationPaiement.Statut.A_VERIFIER))
                throw AbonnementService.conflit("Un paiement est déjà en cours de vérification pour cette facture.");
            if (paiements.existsByFactureIdAndStatut(factureId, PaiementAbonnement.Statut.EN_ATTENTE))
                throw AbonnementService.conflit("Un paiement Mobile Money est en cours sur cette facture.");
            MoyenPaiementKeneyaso moyen = moyens.findById(moyenId).filter(MoyenPaiementKeneyaso::isActif)
                .orElseThrow(() -> requete("Moyen de paiement indisponible."));
            DeclarationPaiement d = new DeclarationPaiement();
            d.setStructureId(structureId);
            d.setFactureId(factureId);
            d.setMoyenId(moyen.getId());
            d.setMoyenLibelle(moyen.getLibelle());
            d.setMoyenType(moyen.getType());
            d.setMontant(facture.getMontantTtc());
            d.setDevise(facture.getDevise());
            d.setReference(ref);
            d.setCommentaire(note);
            d.setJustificatifNom(justificatif.nom());
            d.setJustificatifType(justificatif.type());
            d.setJustificatifTaille(justificatif.contenu().length);
            d.setDeclareLe(Instant.now());
            d.setDeclarePar(auteur);
            long cree = declarations.save(d).getId();
            fichiers.save(new JustificatifPaiement(cree, justificatif.contenu()));
            return cree;
        });
        return vue(declarations.findById(id).orElseThrow(), null, null);
    }

    public List<Vues.Declaration> declarationsDe(long structureId) {
        return declarations.findTop50ByStructureIdOrderByIdDesc(structureId).stream().map(d -> vue(d, null, null)).toList();
    }

    public DeclarationPaiement declarationDe(long structureId, long id) {
        return declarations.findById(id).filter(d -> d.getStructureId().equals(structureId))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Déclaration introuvable."));
    }

    // ------------------------------------------------------------------ vérification par Keneyaso

    /** Au plus 200 déclarations ; noms de structures et numéros de facture lus en une requête chacun. */
    public List<Vues.Declaration> aVerifier(DeclarationPaiement.Statut statut,
                                            java.util.function.Function<Set<Long>, Map<Long, String>> nomsDesStructures) {
        List<DeclarationPaiement> liste = statut == null ? declarations.findTop200ByOrderByIdDesc()
            : declarations.findTop200ByStatutOrderByIdAsc(statut);
        if (liste.isEmpty()) return List.of();
        Map<Long, String> noms = nomsDesStructures.apply(liste.stream().map(DeclarationPaiement::getStructureId)
            .collect(Collectors.toCollection(HashSet::new)));
        Map<Long, String> numeros = factures.findAllById(liste.stream().map(DeclarationPaiement::getFactureId).collect(Collectors.toSet()))
            .stream().collect(Collectors.toMap(FactureAbonnement::getId, FactureAbonnement::getNumero));
        return liste.stream().map(d -> vue(d, noms.get(d.getStructureId()), numeros.get(d.getFactureId()))).toList();
    }

    public byte[] contenu(DeclarationPaiement d) {
        return fichiers.findById(d.getId()).map(JustificatifPaiement::getContenu)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Justificatif introuvable."));
    }

    public DeclarationPaiement declaration(long id) {
        return declarations.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Déclaration introuvable."));
    }

    /** L'argent est encaissé : le règlement est enregistré, la facture est réglée et le reçu émis. */
    public Vues.Declaration valider(long id, String auteur) {
        DeclarationPaiement d = declaration(id);
        if (d.getStatut() != DeclarationPaiement.Statut.A_VERIFIER) throw AbonnementService.conflit("Ce paiement a déjà été traité.");
        Vues.Paiement paiement = reglements.enregistrerReglement(d.getFactureId(), d.getMoyenType(), d.getMontant(),
            d.getReference(), auteur);
        DeclarationPaiement traitee = transaction.execute(s -> {
            DeclarationPaiement x = declaration(id);
            x.setStatut(DeclarationPaiement.Statut.VALIDEE);
            x.setVerifieLe(Instant.now());
            x.setVerifiePar(auteur);
            x.setPaiementId(paiement.id());
            return declarations.save(x);
        });
        prevenir(traitee, "Votre paiement est validé",
            "Keneyaso a bien reçu votre paiement de " + NotificationAbonnement.montant(traitee.getMontant()) + " " + traitee.getDevise()
                + " (référence " + traitee.getReference() + "). " + (paiement.effet() == null ? "" : paiement.effet() + ". ")
                + "Votre reçu est disponible dans « Mon abonnement ».");
        return vue(traitee, null, null);
    }

    public Vues.Declaration refuser(long id, String motif, String auteur) {
        String raison = texte(motif, 255, "Motif du refus requis (255 caractères maximum).", true);
        DeclarationPaiement traitee = transaction.execute(s -> {
            DeclarationPaiement d = declaration(id);
            if (d.getStatut() != DeclarationPaiement.Statut.A_VERIFIER) throw AbonnementService.conflit("Ce paiement a déjà été traité.");
            d.setStatut(DeclarationPaiement.Statut.REFUSEE);
            d.setVerifieLe(Instant.now());
            d.setVerifiePar(auteur);
            d.setMotifRefus(raison);
            return declarations.save(d);
        });
        prevenir(traitee, "Votre paiement n’a pas pu être validé",
            "Keneyaso n’a pas pu confirmer votre paiement (référence " + traitee.getReference() + ") : " + raison
                + ". Vous pouvez déclarer à nouveau le paiement depuis « Mon abonnement ».");
        return vue(traitee, null, null);
    }

    // ------------------------------------------------------------------ outils

    private void prevenir(DeclarationPaiement d, String objet, String texte) {
        try {
            Structure structure = abonnements.structure(d.getStructureId());
            notifications.envoyer(notifications.destinataires(structure), objet, "Bonjour,\n\n" + texte);
        } catch (RuntimeException e) {
            LOG.warn("Avis de vérification du paiement {} non envoyé", d.getId(), e);
        }
    }

    record Justificatif(String nom, String type, byte[] contenu) {}

    /** Accepte une image (JPEG, PNG, WebP) ou un PDF, reconnus à leur contenu et non à leur extension. */
    static Justificatif lire(MultipartFile fichier) {
        if (fichier == null || fichier.isEmpty()) throw requete("Joignez le justificatif du paiement (photo ou PDF).");
        if (fichier.getSize() > TAILLE_MAX) throw requete("Justificatif trop lourd : 5 Mo maximum.");
        byte[] contenu;
        try {
            contenu = fichier.getBytes();
        } catch (IOException e) {
            throw requete("Justificatif illisible.");
        }
        String type = typeReel(contenu);
        if (type == null) throw requete("Format non accepté : envoyez une photo (JPEG, PNG, WebP) ou un PDF.");
        String nom = fichier.getOriginalFilename() == null ? "justificatif" : fichier.getOriginalFilename()
            .replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_");
        if (nom.isBlank()) nom = "justificatif";
        if (nom.length() > 160) nom = nom.substring(nom.length() - 160);
        return new Justificatif(nom, type, contenu);
    }

    static String typeReel(byte[] b) {
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return "application/pdf";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
            && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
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

    private static ResponseStatusException requete(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static Vues.MoyenPaiement vue(MoyenPaiementKeneyaso m) {
        return new Vues.MoyenPaiement(m.getId(), m.getType(), m.getLibelle(), m.getTitulaire(), m.getNumero(),
            m.getInstructions(), m.isActif(), m.getOrdre());
    }

    static Vues.Declaration vue(DeclarationPaiement d, String structureNom, String factureNumero) {
        return new Vues.Declaration(d.getId(), d.getStructureId(), structureNom, d.getFactureId(), factureNumero,
            d.getMoyenId(), d.getMoyenLibelle(), d.getMoyenType(), d.getMontant(), d.getDevise(), d.getReference(),
            d.getCommentaire(), d.getJustificatifNom(), d.getJustificatifType(), d.getJustificatifTaille(),
            d.getStatut(), d.getDeclareLe(), d.getDeclarePar(), d.getVerifieLe(), d.getVerifiePar(), d.getMotifRefus());
    }
}
