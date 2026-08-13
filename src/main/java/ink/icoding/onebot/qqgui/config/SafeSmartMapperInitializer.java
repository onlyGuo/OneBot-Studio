package ink.icoding.onebot.qqgui.config;

import ink.icoding.smartmybatis.conf.SmartConfigHolder;
import ink.icoding.smartmybatis.entity.po.PO;
import ink.icoding.smartmybatis.mapper.base.SmartMapper;
import ink.icoding.smartmybatis.mapper.interfaces.DefaultSmartMapperInitializer;
import ink.icoding.smartmybatis.mapper.interfaces.SmartMapperInitializer;
import ink.icoding.smartmybatis.mapper.provider.dialects.SqlDialects;
import ink.icoding.smartmybatis.utils.entity.ColumnDeclaration;
import ink.icoding.smartmybatis.utils.entity.MapperDeclaration;
import ink.icoding.smartmybatis.utils.entity.MapperUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps SmartMybatis automatic DDL additive on H2. SmartMybatis 3.0.1 compares
 * H2's metadata type name (for example CHARACTER VARYING) with the declaration
 * (for example VARCHAR(100)) and otherwise attempts an invalid multi-column ALTER.
 */
@Component
public class SafeSmartMapperInitializer implements SmartMapperInitializer {
    private static final Logger log = LoggerFactory.getLogger(SafeSmartMapperInitializer.class);
    private static final Object INITIALIZATION_LOCK = new Object();

    private final ApplicationContext applicationContext;
    private final DataSource dataSource;
    private final DefaultSmartMapperInitializer delegate;

    public SafeSmartMapperInitializer(ApplicationContext applicationContext, DataSource dataSource) {
        this.applicationContext = applicationContext;
        this.dataSource = dataSource;
        this.delegate = new DefaultSmartMapperInitializer(applicationContext);
    }

    @Override
    public <T extends PO> void initMapper(SmartMapper<T> smartMapper) {
        synchronized (INITIALIZATION_LOCK) {
            if (SmartConfigHolder.config().isAutoSyncDb()) additiveSync(smartMapper);
            boolean originalAutoSync = SmartConfigHolder.config().isAutoSyncDb();
            SmartConfigHolder.config().setAutoSyncDb(false);
            try {
                // Preserve SmartMybatis's generated-key patch, JSON result maps and init scripts.
                delegate.initMapper(smartMapper);
            } finally {
                SmartConfigHolder.config().setAutoSyncDb(originalAutoSync);
            }
        }
    }

    private <T extends PO> void additiveSync(SmartMapper<T> mapper) {
        Class<?> mapperInterface = mapper.getClass().getInterfaces()[0];
        MapperDeclaration declaration = MapperUtil.getMapperDeclaration(mapperInterface);
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            String catalog = connection.getCatalog();
            String schema = connection.getSchema();
            if (!tableExists(metadata, catalog, schema, declaration.getTableName())) {
                MapperUtil.generateTable(mapper, declaration);
                log.info("Created SmartMybatis table {}", declaration.getTableName());
                return;
            }
            Set<String> columns = existingColumns(metadata, catalog, schema, declaration.getTableName());
            SqlDialects dialect = SmartConfigHolder.getDialect();
            if (!columns.contains(declaration.getPkColumnName().toLowerCase(Locale.ROOT))) {
                String pkType = dialect.javaTypeToSql(declaration.getPkClass(), declaration.getPkAnnotation());
                mapper.executeSql("ALTER TABLE " + dialect.quote(declaration.getTableName()) + " ADD COLUMN "
                        + dialect.buildAutoPkDef(declaration.getPkColumnName(), pkType));
            }
            for (ColumnDeclaration column : declaration.getColumnDeclarations()) {
                if (columns.contains(column.getColumnName().toLowerCase(Locale.ROOT))) continue;
                mapper.executeSql("ALTER TABLE " + dialect.quote(declaration.getTableName()) + " ADD COLUMN "
                        + dialect.buildColumnDef(column.getColumnName(), column.getColumnType(),
                        column.getDescription()));
                log.info("Added SmartMybatis column {}.{}", declaration.getTableName(), column.getColumnName());
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not synchronize table " + declaration.getTableName(), exception);
        }
    }

    private boolean tableExists(DatabaseMetaData metadata, String catalog, String schema, String table)
            throws SQLException {
        try (ResultSet result = metadata.getTables(catalog, schema, table, new String[]{"TABLE"})) {
            if (result.next()) return true;
        }
        try (ResultSet result = metadata.getTables(catalog, schema, null, new String[]{"TABLE"})) {
            while (result.next()) if (table.equalsIgnoreCase(result.getString("TABLE_NAME"))) return true;
        }
        return false;
    }

    private Set<String> existingColumns(DatabaseMetaData metadata, String catalog, String schema, String table)
            throws SQLException {
        Set<String> result = new HashSet<>();
        try (ResultSet columns = metadata.getColumns(catalog, schema, table, null)) {
            while (columns.next()) result.add(columns.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
        }
        if (!result.isEmpty()) return result;
        try (ResultSet columns = metadata.getColumns(catalog, schema, null, null)) {
            while (columns.next()) {
                if (table.equalsIgnoreCase(columns.getString("TABLE_NAME"))) {
                    result.add(columns.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                }
            }
        }
        return result;
    }
}
