package com.szammam.identity.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.szammam.common.web.PageResponse;
import com.szammam.identity.domain.User;
import com.szammam.identity.domain.UserStatus;
import com.szammam.identity.service.UserService;
import com.szammam.identity.service.UserService.CreateUserCommand;
import com.szammam.identity.service.UserService.UpdateUserCommand;
import com.szammam.identity.web.dto.UserDtos.CreateUserRequest;
import com.szammam.identity.web.dto.UserDtos.GrantRoleRequest;
import com.szammam.identity.web.dto.UserDtos.UpdateUserRequest;
import com.szammam.identity.web.dto.UserDtos.UserResponse;
import com.szammam.identity.web.dto.UserDtos.UserRoleResponse;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Validated
public class UserController {

    private final UserService userService;

    @PostMapping
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        User user = userService.create(new CreateUserCommand(request.fullName(), request.phoneNumber(),
                request.email(), request.password(), request.locale(), request.roles()));
        return ResponseEntity.created(URI.create("/api/v1/users/" + user.getId())).body(UserResponse.from(user));
    }

    @GetMapping
    public PageResponse<UserResponse> list(@RequestParam(required = false) UserStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(userService.list(status, pageable), UserResponse::from);
    }

    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return UserResponse.from(userService.get(id));
    }

    @PatchMapping("/{id}")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return UserResponse.from(userService.update(id,
                new UpdateUserCommand(request.fullName(), request.email(), request.locale(), request.status())));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        userService.delete(id);
    }

    @GetMapping("/{id}/roles")
    public List<UserRoleResponse> roles(@PathVariable UUID id) {
        return userService.roles(id).stream().map(UserRoleResponse::from).toList();
    }

    @PutMapping("/{id}/roles/{roleCode}")
    public UserRoleResponse grantRole(@PathVariable UUID id, @PathVariable String roleCode,
            @RequestBody(required = false) GrantRoleRequest request) {
        UUID grantedBy = request == null ? null : request.grantedBy();
        return UserRoleResponse.from(userService.grantRole(id, roleCode, grantedBy));
    }

    @DeleteMapping("/{id}/roles/{roleCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRole(@PathVariable UUID id, @PathVariable String roleCode) {
        userService.revokeRole(id, roleCode);
    }
}
