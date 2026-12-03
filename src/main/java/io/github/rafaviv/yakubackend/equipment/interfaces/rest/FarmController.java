package io.github.rafaviv.yakubackend.equipment.interfaces.rest;

import io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources.OwnFarmResource;
import io.github.rafaviv.yakubackend.shared.security.FarmAccessGuard;
import io.github.rafaviv.yakubackend.equipment.domain.model.commands.CreateFarmCommand;
import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetFarmByIdQuery;
import io.github.rafaviv.yakubackend.equipment.domain.model.queries.GetFarmsByOwnerIdQuery;
import io.github.rafaviv.yakubackend.equipment.domain.services.FarmCommandService;
import io.github.rafaviv.yakubackend.equipment.domain.services.FarmQueryService;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources.CreateFarmResource;
import io.github.rafaviv.yakubackend.equipment.interfaces.rest.resources.FarmResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/farms")
public class FarmController {

    private final FarmCommandService farmCommandService;
    private final FarmQueryService farmQueryService;

    private final FarmAccessGuard farmAccessGuard;

    public FarmController(FarmCommandService farmCommandService, FarmQueryService farmQueryService,
                          FarmAccessGuard farmAccessGuard) {
        this.farmAccessGuard = farmAccessGuard;
        this.farmCommandService = farmCommandService;
        this.farmQueryService = farmQueryService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FarmResource> createFarm(@RequestBody CreateFarmResource resource, org.springframework.security.core.Authentication authentication) {
        io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl userDetails = 
            (io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl) authentication.getPrincipal();
        Long adminId = userDetails.getId();
        
        if (!farmQueryService.handle(new GetFarmsByOwnerIdQuery(adminId)).isEmpty()) {
            throw new IllegalStateException("This account already has a farm");
        }

        CreateFarmCommand command = new CreateFarmCommand(resource.name(), adminId, resource.address());
        var farm = farmCommandService.handle(command);
        if (farm.isEmpty()) return ResponseEntity.badRequest().build();
        
        var createdFarm = farm.get();
        var farmResource = new FarmResource(createdFarm.getId(), createdFarm.getName(), createdFarm.getOwnerId(), createdFarm.getAddress(), createdFarm.getFarmToken());

        return new ResponseEntity<>(farmResource, HttpStatus.CREATED);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteFarm(@PathVariable Long id) {
        farmAccessGuard.requireSameFarm(id);
        try {
            farmCommandService.deleteFarm(id);
            return ResponseEntity.noContent().build();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }



    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<FarmResource>> getAllFarmsByOwner(org.springframework.security.core.Authentication authentication) {
        io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl userDetails = 
            (io.github.rafaviv.yakubackend.iam.infrastructure.authorization.sfs.model.UserDetailsImpl) authentication.getPrincipal();
        Long adminId = userDetails.getId();
        
        var query = new GetFarmsByOwnerIdQuery(adminId);
        var farms = farmQueryService.handle(query);
        var resources = farms.stream()
                .map(farm -> new FarmResource(farm.getId(), farm.getName(), farm.getOwnerId(), farm.getAddress(), farm.getFarmToken()))
                .collect(Collectors.toList());
        return ResponseEntity.ok(resources);
    }

    @GetMapping("/me")
    public ResponseEntity<OwnFarmResource> getOwnFarm() {
        Long farmId = farmAccessGuard.requireCurrentFarmId();
        return farmQueryService.handle(new GetFarmByIdQuery(farmId))
                .map(farm -> ResponseEntity.ok(new OwnFarmResource(
                        farm.getId(), farm.getName(), farm.getOwnerId(), farm.getAddress())))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FarmResource> getFarmById(@PathVariable Long id) {
        farmAccessGuard.requireSameFarm(id);
        var query = new GetFarmByIdQuery(id);
        var farm = farmQueryService.handle(query);
        
        if (farm.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        
        var foundFarm = farm.get();
        var farmResource = new FarmResource(foundFarm.getId(), foundFarm.getName(), foundFarm.getOwnerId(), foundFarm.getAddress(), foundFarm.getFarmToken());
        
        return ResponseEntity.ok(farmResource);
    }

    @PatchMapping("/{id}/token")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FarmResource> regenerateToken(@PathVariable Long id) {
        farmAccessGuard.requireSameFarm(id);
        return farmCommandService.regenerateToken(id)
                .map(farm -> ResponseEntity.ok(new FarmResource(farm.getId(), farm.getName(), farm.getOwnerId(), farm.getAddress(), farm.getFarmToken())))
                .orElse(ResponseEntity.notFound().build());
    }

}
