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

    @GetMapping("/tarifs")
    public List<Tarif> tarifs(@AuthenticationPrincipal Utilisateur principal) {
        verifier(principal);
        Map<ModuleStructure, Long> valeurs = new EnumMap<>(ModuleStructure.class);
        tarifs.findAll().forEach(tarif -> valeurs.put(tarif.getModule(), tarif.getMontantMensuel()));
        return Arrays.stream(ModuleStructure.values()).map(module -> new Tarif(module, valeurs.get(module))).toList();
    }

    @PutMapping("/tarifs/{module}")
    public Tarif tarifer(@AuthenticationPrincipal Utilisateur principal, @PathVariable ModuleStructure module,
                         @RequestBody Montant demande) {
        verifier(principal);
        if (demande.montantMensuel() == null || demande.montantMensuel() < 0 || demande.montantMensuel() > 1_000_000_000L)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Montant mensuel invalide.");
        TarifModule tarif = tarifs.findById(module).orElseGet(() -> {
            TarifModule nouveau = new TarifModule();
            nouveau.setModule(module);
            return nouveau;
        });
        tarif.setMontantMensuel(demande.montantMensuel());
        tarifs.save(tarif);
        return new Tarif(module, tarif.getMontantMensuel());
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
    public record Tarif(ModuleStructure module, Long montantMensuel) {}
    public record Montant(Long montantMensuel) {}
}
