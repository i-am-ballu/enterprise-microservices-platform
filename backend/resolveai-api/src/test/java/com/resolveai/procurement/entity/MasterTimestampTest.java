package com.resolveai.procurement.entity;

import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.type.BasicType;
import org.hibernate.type.descriptor.WrapperOptions;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class MasterTimestampTest {

    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Asia/Kolkata"})
    void extractsDatetimeFieldsDirectly(String zone) throws Exception {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(zone)));
            verifyMappings();
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private void verifyMappings() throws Exception {
        // Build the actual entity mappings offline. Only the JDBC result row is simulated.
        try (var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.jdbc.time_zone", "UTC")
                .build()) {
            var fields = Map.of(
                    Supplier.class, new String[]{"createdAt", "updatedAt"},
                    Product.class, new String[]{"createdAt", "updatedAt"},
                    PurchaseOrder.class, new String[]{"createdAt"},
                    GoodsReceiptNote.class, new String[]{"recordedAt"},
                    ProcurementInvoice.class, new String[]{"recordedAt"},
                    InventorySnapshot.class, new String[]{"snapshotAt", "recordedAt"},
                    ProductionRequirement.class, new String[]{"requiredBy", "recordedAt"},
                    SupplierConfirmation.class, new String[]{"recordedAt", "promisedAt"});
            var sources = new MetadataSources(registry).addAnnotatedClass(PurchaseOrderLine.class)
                    .addAnnotatedClass(GoodsReceiptLine.class)
                    .addAnnotatedClass(ProcurementInvoiceLine.class);
            fields.keySet().forEach(sources::addAnnotatedClass);
            var metadata = sources.buildMetadata();
            var options = mock(WrapperOptions.class);
            when(options.getJdbcTimeZone()).thenReturn(TimeZone.getTimeZone("UTC"));
            var row = mock(ResultSet.class);
            var stored = LocalDateTime.parse("2026-12-27T12:36:36.418");
            when(row.getObject(1, LocalDateTime.class)).thenReturn(stored);
            for (var entry : fields.entrySet()) {
                var entity = metadata.getEntityBinding(entry.getKey().getName());
                for (String field : entry.getValue()) {
                    var type = (BasicType<?>) entity.getProperty(field).getType();
                    Object value = type.getJdbcValueExtractor().extract(row, 1, options);
                    assertThat(value).as("%s.%s", entity.getEntityName(), field).isEqualTo(stored);
                }
            }
        }
    }
}
