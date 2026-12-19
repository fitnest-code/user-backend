package az.fitnest.user.configuration;

import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.type.SqlTypes;

/** One date-time column type: LocalDateTime fields get timestamptz too, so new columns match the rest. */
public class TimestamptzDialect extends PostgreSQLDialect {

    @Override
    protected String columnType(int sqlTypeCode) {
        return super.columnType(sqlTypeCode == SqlTypes.TIMESTAMP ? SqlTypes.TIMESTAMP_WITH_TIMEZONE : sqlTypeCode);
    }
}
