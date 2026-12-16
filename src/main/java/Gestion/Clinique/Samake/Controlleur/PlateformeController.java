package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.config.Acces;
import Gestion.Clinique.Samake.Model.ModuleStructure;
import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.*;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.*;

@Acces(Acces.Perimetre.PLATEFORME)
@RestController
@RequestMapping("/api/plateforme/structures")
@RequiredArgsConstructor
public class PlateformeController {
    private final StructureRepository structures;
    private final Gestion.Clinique.Samake.Service.StructureProvisioning provisioning;
    private final TarifModuleRepository tarifs;



    private void verifier(Utilisateur principal) {
        if (!(principal instanceof Gestion.Clinique.Samake.SecurityConfig.PlatformPrincipal)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    @GetMapping
    public List<Structure> lister(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        return structures.findAll();
    }

    /** États reconnus par la recherche ; « Expire bientôt » = dans les 30 prochains jours. */
    static final Set<String> ETATS = Set.of("TOUS", "ACTIVE", "EXPIRE_BIENTOT", "EXPIREE", "SUSPENDUE", "SANS_MODULE");
    static final int JOURS_ALERTE = 30;

    /** Liste paginée côté base : supporte des dizaines de milliers d'établissements. */
    @GetMapping("/page")
    public Gestion.Clinique.Samake.DTO.PageResultat<Structure> page(@AuthenticationPrincipal Utilisateur principal,
            @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "TOUS") String etat,
            @RequestParam(required = false) ModuleStructure module, @RequestParam(defaultValue = "recent") String tri,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int taille) {
        verifier(principal);
        if (!ETATS.contains(etat)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "État inconnu.");
        if (q.length() > 120) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recherche trop longue.");
        org.springframework.data.domain.Sort ordre = switch (tri) {
            case "nom" -> org.springframework.data.domain.Sort.by("nom").ascending();
            case "echeance" -> org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Order.asc("abonnementJusquau").nullsLast());
            default -> org.springframework.data.domain.Sort.by("id").descending();
        };
        LocalDate aujourdhui = LocalDate.now(java.time.ZoneOffset.UTC);
        return Gestion.Clinique.Samake.DTO.PageResultat.de(structures.rechercher(Gestion.Clinique.Samake.DTO.PageResultat.motif(q), etat, module,
                aujourdhui, aujourdhui.plusDays(JOURS_ALERTE), Gestion.Clinique.Samake.DTO.PageResultat.demande(page, taille, ordre)));
    }

    /** Chiffres du tableau de bord, calculés par la base (quelques requêtes d'agrégat, quel que soit le nombre d'établissements). */
    @GetMapping("/indicateurs")
    public Indicateurs indicateurs(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        LocalDate aujourdhui = LocalDate.now(java.time.ZoneOffset.UTC);
        Map<ModuleStructure, TarifModule> prix = new EnumMap<>(ModuleStructure.class);
        tarifs.findAll().forEach(t -> prix.put(t.getModule(), t));
        Map<ModuleStructure, Long> parModule = new EnumMap<>(ModuleStructure.class);
        for (Object[] ligne : structures.enServiceParModule(aujourdhui)) parModule.put((ModuleStructure) ligne[0], (Long) ligne[1]);
        long revenu = 0;
        boolean tarifsManquants = false;
        List<ModuleEnService> modules = new ArrayList<>();
        for (ModuleStructure m : ModuleStructure.values()) {
            long n = parModule.getOrDefault(m, 0L);
            Long mensuel = prix.get(m) == null ? null : prix.get(m).getMontantMensuel();
            if (n > 0 && mensuel == null) tarifsManquants = true;
            if (mensuel != null) revenu += n * mensuel;
            modules.add(new ModuleEnService(m, m.libelle(), n, mensuel));
        }
        long total = structures.count(), suspendues = structures.countByActiveFalse(), expirees = structures.expirees(aujourdhui);
        long sansModule = structures.sansModule(aujourdhui);
        return new Indicateurs(total, total - suspendues - expirees - sansModule, structures.expirentBientot(aujourdhui, aujourdhui.plusDays(JOURS_ALERTE)),
                expirees, suspendues, sansModule, revenu, tarifsManquants, modules);
    }

    public record ModuleEnService(ModuleStructure module, String libelle, long structures, Long montantMensuel) {}
    public record Indicateurs(long total, long actives, long expirentBientot, long expirees, long suspendues, long sansModule,
                              long revenuMensuel, boolean tarifsManquants, List<ModuleEnService> modules) {}

    @GetMapping("/tarifs")
    public List<Tarif> tarifs(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        Map<ModuleStructure, TarifModule> valeurs = new EnumMap<>(ModuleStructure.class);
        tarifs.findAll().forEach(tarif -> valeurs.put(tarif.getModule(), tarif));
        return Arrays.stream(ModuleStructure.values()).map(module -> Tarif.de(module, valeurs.get(module))).toList();
    }

    @PutMapping("/tarifs/{module}")
    public Tarif tarifer(@AuthenticationPrincipal Utilisateur principal, @PathVariable ModuleStructure module,
                         @RequestBody Montant demande) {
        verifier(principal);
        if (demande.montantMensuel() == null || demande.montantMensuel() < 0 || demande.montantMensuel() > 1_000_000_000L)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Montant mensuel invalide.");
        if (demande.prixUnitaire() != null && (demande.prixUnitaire() < 0 || demande.prixUnitaire() > 10_000_000L))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prix unitaire invalide.");
        if (demande.franchiseMensuelle() != null && (demande.franchiseMensuelle() < 0 || demande.franchiseMensuelle() > 10_000_000L))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre d’unités incluses invalide.");
        TarifModule tarif = tarifs.findById(module).orElseGet(() -> {
            TarifModule nouveau = new TarifModule();
            nouveau.setModule(module);
            return nouveau;
        });
        tarif.setMontantMensuel(demande.montantMensuel());
        if (demande.prixUnitaire() != null) tarif.setPrixUnitaire(demande.prixUnitaire());
        if (demande.franchiseMensuelle() != null) tarif.setFranchiseMensuelle(demande.franchiseMensuelle());
        tarifs.save(tarif);
        return Tarif.de(module, tarif);
    }

    @PutMapping("/{id}/abonnement")
    @Transactional
    public Structure abonnement(@AuthenticationPrincipal Utilisateur principal, @PathVariable long id, @RequestBody Abonnement demande) {
        verifier(principal);
        Structure structure = structures.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Objects.equals(demande.version(), structure.getVersion())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (demande.modules() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        structure.setModules(new HashSet<>(demande.modules()));
        structure.setActive(demande.active());
        structure.setAbonnementJusquau(demande.jusquau());
        return structures.saveAndFlush(structure);
    }

    @PostMapping
    public Structure creer(@AuthenticationPrincipal Utilisateur principal, @RequestBody Creation demande) {
        verifier(principal);
        return provisioning.creer(demande);
    }

    public record Creation(String nom, String email, String password, Set<ModuleStructure> modules, LocalDate jusquau) {}
    public record Abonnement(Long version, boolean active, LocalDate jusquau, Set<ModuleStructure> modules) {}
    /** Tarif d'un module : forfait mensuel, puis prix par unité au-delà des unités incluses chaque mois. */
    public record Tarif(ModuleStructure module, String libelle, Long montantMensuel, long prixUnitaire,
                        long franchiseMensuelle, String unite, String unites) {
        static Tarif de(ModuleStructure module, TarifModule tarif) {
            return new Tarif(module, module.libelle(), tarif == null ? null : tarif.getMontantMensuel(),
                tarif == null ? 0 : tarif.getPrixUnitaire(), tarif == null ? 0 : tarif.getFranchiseMensuelle(),
                module.unite(), module.unites());
        }
    }
    /** {@code prixUnitaire} et {@code franchiseMensuelle} absents : valeurs inchangées. */
    public record Montant(Long montantMensuel, Long prixUnitaire, Long franchiseMensuelle) {}
}
