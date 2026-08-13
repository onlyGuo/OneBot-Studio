package ink.icoding.onebot.qqgui;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:onebot-context-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.mybatis.smart.auto-sync-db=true"
})
class OneBotQqGuiApplicationTests {

    @Test
    void contextLoads() {
    }

}
