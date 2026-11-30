package Gestion.Clinique.Samake.DTO;

import Gestion.Clinique.Samake.Model.Utilisateur;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.util.List;

public record UtilisateurAdminDTO(
        @JsonUnwrapped Utilisateur utilisateur,
        List<String> permissions,
        boolean permissionsPersonnalisees) {

    public UtilisateurAdminDTO(Utilisateur utilisateur) {
        this(utilisateur, utilisateur.permissionsEffectives(), utilisateur.hasPermissionsPersonnalisees());
    }
}
