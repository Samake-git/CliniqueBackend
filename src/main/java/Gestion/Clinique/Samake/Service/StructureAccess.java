package Gestion.Clinique.Samake.Service;

import Gestion.Clinique.Samake.Model.*;
import Gestion.Clinique.Samake.Repository.StructureRepository;
import Gestion.Clinique.Samake.SecurityConfig.StructureContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StructureAccess {
    private final StructureRepository structures;
    public Structure current() {
        return structures.findById(StructureContext.id())
            .orElseThrow(() -> new AccessDeniedException("Structure inconnue"));
    }
    public List<String> permissions(Utilisateur user) {
        Structure structure = current();
        return user.permissionsEffectives().stream()
            .filter(permission -> structure.moduleActif(ModuleStructure.forPermission(permission))).toList();
    }
}
