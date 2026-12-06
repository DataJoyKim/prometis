package com.prometis.appbuilder.app.plugin;

import com.prometis.appbuilder.app.datasource.LookupKey;
import com.prometis.appbuilder.app.datasource.database.DataSourceDatabaseRegister;
import com.prometis.plugin.api.PluginContext;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * 플러그인에 열어주는 호스트 기능. 실행한 애플리케이션의 데이터소스만 보인다.
 */
class HostPluginContext implements PluginContext {
    private final String applicationId;

    HostPluginContext(String applicationId) {
        this.applicationId = applicationId;
    }

    @Override
    public String getApplicationId() {
        return applicationId;
    }

    @Override
    public Optional<DataSource> findDataSource(String dataSourceName) {
        if(dataSourceName == null || dataSourceName.isBlank()) {
            return Optional.empty();
        }

        LookupKey lookupKey = LookupKey.generateKey(applicationId, dataSourceName);
        if(DataSourceDatabaseRegister.getDataSource(lookupKey) == null) {
            return Optional.empty();
        }

        return Optional.of(new ConnectionOnlyDataSource(lookupKey));
    }

    /**
     * 커넥션을 꺼내는 것만 허용한다. 실제 풀(HikariDataSource)을 그대로 넘기면 플러그인이 형변환해서 close 하거나 설정을 바꿀 수 있다.
     * 풀을 붙잡지 않고 부를 때마다 등록된 풀을 찾는다. 플러그인이 이 객체를 오래 들고 있어도 콘솔에서 [갱신] 한 새 풀을 쓰고,
     * 갱신으로 닫힌 옛 풀에 매달리지 않는다.
     */
    private static final class ConnectionOnlyDataSource implements DataSource {
        private final LookupKey lookupKey;

        private ConnectionOnlyDataSource(LookupKey lookupKey) {
            this.lookupKey = lookupKey;
        }

        private DataSource delegate() throws SQLException {
            DataSource dataSource = DataSourceDatabaseRegister.getDataSource(lookupKey);
            if(dataSource == null) {
                throw new SQLException("등록되지 않았거나 삭제된 데이터소스입니다. [" + lookupKey.getDataSourceName() + "]");
            }
            return dataSource;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return delegate().getConnection();
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            throw new SQLFeatureNotSupportedException("플러그인에서는 등록된 계정으로만 연결할 수 있습니다.");
        }

        @Override
        public PrintWriter getLogWriter() throws SQLException {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) throws SQLException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public void setLoginTimeout(int seconds) throws SQLException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public int getLoginTimeout() throws SQLException {
            return delegate().getLoginTimeout();
        }

        @Override
        public Logger getParentLogger() throws SQLFeatureNotSupportedException {
            throw new SQLFeatureNotSupportedException();
        }

        @Override
        public <T> T unwrap(Class<T> iface) throws SQLException {
            if(iface.isInstance(this)) {
                return iface.cast(this);
            }
            throw new SQLException("플러그인에서는 데이터소스를 풀 수 없습니다. [" + iface.getName() + "]");
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) {
            return iface.isInstance(this);
        }
    }
}
