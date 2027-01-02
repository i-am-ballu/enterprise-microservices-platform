package com.resolveai.scenario;

import com.resolveai.identity.entity.*;
import com.resolveai.identity.repository.RoleRepository;
import com.resolveai.identity.service.CredentialService;
import com.resolveai.identity.service.PasswordService;
import com.resolveai.incident.detection.DeliveryIncidentCreator;
import com.resolveai.procurement.entity.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.*;

// Source fixtures only. Business cases, incidents, evidence and audit belong to the real command.
final class SimulatedDelivery {
    record Scope(String label, long order, long line, long recorder) {}
    private final EntityManager em;
    private final ApplicationContext app;
    private final TransactionTemplate tx;

    SimulatedDelivery(ApplicationContext app) {
        this.app = app;
        em = SharedEntityManagerCreator.createSharedEntityManager(app.getBean(EntityManagerFactory.class));
        tx = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
    }

    private <T> T insert(T entity) {
        em.persist(entity);
        return entity;
    }

    private long account(String name, String secret, RoleCode role) {
        var hash = app.getBean(PasswordService.class).encode(secret);
        var user = insert(new AppUser(name, hash, "Simulation " + name, true));
        var membership = app.getBean(RoleRepository.class).findByRoleCode(role).orElseThrow();
        insert(new UserRole(user, membership, null));
        return user.getUserId();
    }

    long finance(String label, String secret) {
        return Objects.requireNonNull(tx.execute(status -> account(label, secret, AUTHORIZED_FINANCE_USER)));
    }

    Scope seed(String label, String secret) {
        return seed(label,secret,BigDecimal.valueOf(1000));
    }

    Scope seed(String label, String secret, BigDecimal statedAmount) {
        return Objects.requireNonNull(tx.execute(status -> {
            long owner = account("sim." + label, secret, PROCUREMENT_EXECUTIVE);
            long recorder = account("stock." + label, UUID.randomUUID().toString().substring(0, 20), WAREHOUSE_MANAGER);
            var supplier = insert(new Supplier("SIM-" + label, "Simulation supplier", true, true));
            var product = insert(new Product("SIM-" + label, "Simulation component", "EA", true, true));
            var today = LocalDate.now(ZoneOffset.UTC);
            var order = insert(new PurchaseOrder("SIM-" + label, supplier, owner, today, true));
            var thousand = BigDecimal.valueOf(1000);
            var line = insert(new PurchaseOrderLine(order, 1, product, thousand));
            insert(new SupplierConfirmation(line, "CLAIM-" + label, 1, SupplierConfirmationType.DELIVERY_CLAIM,
                    thousand, null, true, "Simulation claim", null));
            var invoice = insert(new ProcurementInvoice(order, "INV-" + label, today, statedAmount, "USD",
                    "Simulation invoice", true));
            insert(new ProcurementInvoiceLine(invoice, line, thousand, BigDecimal.ONE, thousand));
            insert(new ProductionRequirement(line, BigDecimal.valueOf(900),
                    OffsetDateTime.now(ZoneOffset.UTC).plusDays(1).truncatedTo(ChronoUnit.MILLIS),
                    "Simulation production plan", true));
            var scope = new Scope(label, order.getPurchaseOrderId(), line.getPoLineId(), recorder);
            receipt(scope, line, 1, 700);
            return scope;
        }));
    }

    private void receipt(Scope scope, PurchaseOrderLine line, int number, int quantity) {
        String reference = "SIM-" + scope.label() + "-" + number;
        var note = insert(new GoodsReceiptNote(line.getPurchaseOrder(), reference, 1, LocalDate.now(ZoneOffset.UTC),
                GoodsReceiptDocumentStatus.ACCEPTED, true, reference, scope.recorder(), null, null));
        insert(new GoodsReceiptLine(note, line, BigDecimal.valueOf(quantity), GoodsReceiptLineStatus.ACCEPTED, reference));
    }

    // A separate measured input, never computed from the GRNs.
    void observeStock(Scope scope, OffsetDateTime measured) {
        tx.executeWithoutResult(status -> {
            var line = em.find(PurchaseOrderLine.class, scope.line());
            insert(new InventorySnapshot(line.getProduct(), BigDecimal.valueOf(700), "EA", measured,
                    "Simulation independent count", true));
        });
    }

    void complete(Scope scope) {
        tx.executeWithoutResult(status -> receipt(scope, em.find(PurchaseOrderLine.class, scope.line()), 2, 300));
    }

    DeliveryIncidentCreator.Result command(Scope scope, String secret, DeliveryIncidentCreator.Status expected) {
        var actor = app.getBean(CredentialService.class).authenticate("sim." + scope.label(), secret);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor, null,
                actor.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r.name())).toList()));
        try {
            SecurityContextHolder.setContext(context);
            var result = app.getBean(DeliveryIncidentCreator.class).create(scope.order(), scope.line());
            if (result.status() != expected) throw new IllegalStateException("Unexpected incident outcome " + result.status());
            return result;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
