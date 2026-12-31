package pt.psoft.g1.psoftg1.membershipclosure;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import pt.psoft.g1.psoftg1.usermanagement.model.Reader;
import pt.psoft.g1.psoftg1.usermanagement.repositories.UserRepository;

/** What closing a membership means for the reader: the same correct password no longer gives a token. */
@SpringBootTest @AutoConfigureMockMvc @Transactional
class DisabledAccountLoginIT {
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;

    @Test
    void aDisabledReaderCannotLogIn() throws Exception {
        var user = users.save(Reader.newReader("left@example.com", "ReaderLocal!123", "Former Reader"));
        var login = post("/api/public/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"left@example.com\",\"password\":\"ReaderLocal!123\"}");
        mvc.perform(login).andExpect(status().isOk()).andExpect(header().exists("Authorization"));
        user.setEnabled(false);
        users.save(user);
        mvc.perform(login).andExpect(status().isUnauthorized()).andExpect(header().doesNotExist("Authorization"));
    }
}
