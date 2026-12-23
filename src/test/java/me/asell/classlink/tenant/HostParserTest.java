package me.asell.classlink.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import me.asell.classlink.tenant.HostParser.Host;
import me.asell.classlink.tenant.HostParser.Kind;
import org.junit.jupiter.api.Test;

class HostParserTest {

    private static final String PROD = "classlink.asell.me";

    @Test
    void baseDomainIsThePlatformSite() {
        assertThat(HostParser.parse("classlink.asell.me", PROD)).isEqualTo(new Host(Kind.PLATFORM, null));
        assertThat(HostParser.parse("localhost", "localhost")).isEqualTo(new Host(Kind.PLATFORM, null));
    }

    @Test
    void oneLevelSubdomainIsAnInstitute() {
        assertThat(HostParser.parse("royal.classlink.asell.me", PROD)).isEqualTo(new Host(Kind.INSTITUTE, "royal"));
        assertThat(HostParser.parse("royal.localhost", "localhost")).isEqualTo(new Host(Kind.INSTITUTE, "royal"));
    }

    @Test
    void hostIsCaseInsensitive() {
        assertThat(HostParser.parse("Royal.CLASSLINK.Asell.ME", PROD)).isEqualTo(new Host(Kind.INSTITUTE, "royal"));
    }

    @Test
    void otherHostsAreUnknown() {
        assertThat(HostParser.parse("a.b.classlink.asell.me", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse("asell.me", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse("evilclasslink.asell.me", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse("royal.classlink.asell.me.evil.com", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse("127.0.0.1", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse("", PROD).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(HostParser.parse(null, PROD).kind()).isEqualTo(Kind.UNKNOWN);
    }
}
