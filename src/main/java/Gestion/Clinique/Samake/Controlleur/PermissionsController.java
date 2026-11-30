package Gestion.Clinique.Samake.Controlleur;

import Gestion.Clinique.Samake.SecurityConfig.Permission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/admin/permissions")
public class PermissionsController {
    @GetMapping
    public List<String> catalogue() {
        return Arrays.stream(Permission.values()).map(Permission::code).toList();
    }
}
