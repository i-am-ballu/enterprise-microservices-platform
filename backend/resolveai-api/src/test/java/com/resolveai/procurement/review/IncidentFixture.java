package com.resolveai.procurement.review;

import com.resolveai.identity.service.UserInfo;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.resolveai.identity.entity.RoleCode.PROCUREMENT_EXECUTIVE;

final class IncidentFixture {
    final JdbcTemplate jdbc;
    final String code = UUID.randomUUID().toString();
    final long actor, warehouse, supplier, order, line, grn;

    IncidentFixture(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        actor = user();
        warehouse = user();
        jdbc.update("INSERT INTO user_role(user_id,role_id) SELECT ?,role_id FROM `role` WHERE role_code='PROCUREMENT_EXECUTIVE'", actor);
        jdbc.update("INSERT INTO supplier(supplier_code,name,active,is_simulated) VALUES (?,'Fixture',1,1)", code);
        supplier = last();
        jdbc.update("""
                INSERT INTO purchase_order(po_number,supplier_id,created_by_user_id,status,ordered_at,is_simulated)
                VALUES (?,?,?,'OPEN','2026-01-01',1)
                """, code, supplier, actor);
        order = last();
        line = addLine(1);
        grn = receipt(line, 700);
    }

    long last() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    long user() {
        jdbc.update("INSERT INTO app_user(username,password_hash,display_name,active) VALUES (?,?,'Fixture',1)",
                UUID.randomUUID().toString(), UUID.randomUUID().toString());
        return last();
    }

    long addLine(int number) {
        var product = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO product(product_code,description,unit_of_measure,active,is_simulated)
                VALUES (?,'Fixture','EA',1,1)
                """, product);
        jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,line_number,product_id,product_code,
                description,ordered_quantity,unit_of_measure) VALUES (?,?,?,?,'Fixture',1000,'EA')
                """, order, number, last(), product);
        long id = last();
        jdbc.update("""
                INSERT INTO supplier_confirmation(purchase_order_id,supplier_id,po_line_id,supplier_reference,
                document_revision,confirmation_type,confirmed_quantity,is_simulated,source_reference)
                VALUES (?,?,?,?,1,'DELIVERY_CLAIM',1000,1,'Fixture')
                """, order, supplier, id, code);
        return id;
    }

    long receipt(long item, int amount) {
        jdbc.update("""
                INSERT INTO goods_receipt_note(supplier_id,purchase_order_id,source_grn_number,document_revision,
                    receipt_date,document_status,is_simulated,source_reference,recorded_by_user_id)
                VALUES (?,?,?,1,'2026-01-02','POSTED',1,'Fixture',?)
                """, supplier, order, UUID.randomUUID().toString(), warehouse);
        long id = last();
        jdbc.update("""
                INSERT INTO goods_receipt_line(grn_id,purchase_order_id,po_line_id,received_quantity,line_status)
                VALUES (?,?,?,?,'POSTED')
                """, id, order, item, amount);
        return id;
    }

    void login() {
        var user = new UserInfo(actor, "fixture", "Procurement", true, Set.of(PROCUREMENT_EXECUTIVE));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT_EXECUTIVE"))));
    }
}
