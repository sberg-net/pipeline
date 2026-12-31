package net.sberg.openkim.pipeline;

import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.internet.MimeMessage;
import net.sberg.openkim.pipeline.atomics.mail.MailGetSession;
import net.sberg.openkim.pipeline.atomics.mail.MailImapGetMessages;
import net.sberg.openkim.pipeline.atomics.mail.MailKeys;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MailImapTest extends MailKeys {

    @SuppressWarnings("unchecked")
    @Test
    void testMailImapGetMessages() throws Exception {

        String protocol = "imap";

        Map<String, Object> sessionProps = new HashMap<>() {{
            put("mail.store.protocol", protocol);
            put("mail." + protocol + ".host", System.getenv("mail_host"));
            put("mail." + protocol + ".port", "143");
            put("mail." + protocol + ".starttls.enable", "true");
        }};
        Map<String, Object> getImapMessages = new HashMap<>() {{
            put(MAIL_SESSION_PROPS, sessionProps);
            put(MAIL_GETMESSAGES_PASSWORD, System.getenv("mail_pwd"));
            put(MAIL_GETMESSAGES_USER, System.getenv("mail_user"));
            put(MAIL_GETMESSAGES_FOLDER, "pipeline");
            put(MAIL_GETMESSAGES_FLAGS, new ArrayList<Flags.Flag>(){{ add(Flags.Flag.SEEN); }});
            put(MAIL_GETMESSAGES_FOLDERMODE, Folder.READ_WRITE);
            //put(MAIL_GETMESSAGES_EXPUNGE, true); // Flag Deleted (Flags.Flag.DELETED) must be set before expunge
        }};

        getImapMessages = new MailGetSession()
                .andThen(new MailImapGetMessages())
                .execute(getImapMessages);

        List<MimeMessage> messages = (List<MimeMessage>)getImapMessages.get(MAIL_GETMESSAGES);
        if (messages != null) {
            for(Message m : messages) {
                System.out.println(m.getSubject());
            }
        }
    }
}
