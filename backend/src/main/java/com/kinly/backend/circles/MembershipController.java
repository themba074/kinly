package com.kinly.backend.circles;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class MembershipController {
    private final MembershipService memberships;

    MembershipController(MembershipService memberships) {
        this.memberships = memberships;
    }

    @GetMapping("/api/v1/circles/{circleId}/members")
    ResponseEntity<List<MembershipService.MemberView>> members(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.listMembers(jwt, circleId));
    }

    @GetMapping("/api/v1/circles/{circleId}/invitations")
    ResponseEntity<List<MembershipService.InvitationView>> invitations(
            @AuthenticationPrincipal Jwt jwt, @PathVariable("circleId") UUID circleId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.listInvitations(jwt, circleId));
    }

    @PostMapping("/api/v1/circles/{circleId}/invitations")
    ResponseEntity<MembershipService.InvitationCreated> invite(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @RequestBody(required = false) MembershipRequests.CreateInvitation request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(memberships.createInvitation(jwt, circleId, request));
    }

    @DeleteMapping("/api/v1/circles/{circleId}/invitations/{invitationId}")
    ResponseEntity<Void> cancel(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @PathVariable("invitationId") UUID invitationId) {
        memberships.cancel(jwt, circleId, invitationId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/v1/invitations/review")
    ResponseEntity<MembershipService.InvitationReview> review(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) MembershipRequests.Secret request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.review(jwt, request));
    }

    @PostMapping("/api/v1/invitations/accept")
    ResponseEntity<MembershipService.MemberView> accept(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) MembershipRequests.AcceptInvitation request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.accept(jwt, request));
    }

    @PostMapping("/api/v1/invitations/decline")
    ResponseEntity<Void> decline(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) MembershipRequests.Secret request) {
        memberships.decline(jwt, request);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PatchMapping("/api/v1/circles/{circleId}/members/{accountId}")
    ResponseEntity<MembershipService.MemberView> role(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @PathVariable("accountId") UUID accountId,
            @RequestBody(required = false) MembershipRequests.ChangeRole request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.changeRole(jwt, circleId, accountId, request));
    }

    @DeleteMapping("/api/v1/circles/{circleId}/members/{accountId}")
    ResponseEntity<Void> remove(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @PathVariable("accountId") UUID accountId) {
        memberships.remove(jwt, circleId, accountId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/v1/circles/{circleId}/ownership")
    ResponseEntity<MembershipService.MemberView> transfer(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @RequestBody(required = false) MembershipRequests.TransferOwnership request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.transfer(jwt, circleId, request));
    }

    @ExceptionHandler(CircleFailure.class)
    ResponseEntity<Map<String, String>> failure(CircleFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND", "INVITATION_UNAVAILABLE" -> HttpStatus.NOT_FOUND;
            case "CIRCLE_MEMBER_LIMIT_REACHED" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        String message = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND" -> "Circle unavailable";
            case "INVITATION_UNAVAILABLE" -> "Invitation unavailable";
            case "CIRCLE_MEMBER_LIMIT_REACHED" -> "Circle membership limit reached";
            case "INVALID_MEMBERSHIP" -> "Membership change is invalid";
            default -> "Invitation details are invalid";
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("code", failure.code(), "message", message));
    }
}
