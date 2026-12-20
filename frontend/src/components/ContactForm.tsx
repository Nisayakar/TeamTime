import { useEffect, useState, type ChangeEvent } from "react";
import { useForm } from "@formspree/react";

const emptyFields = {
    name: "",
    email: "",
    subject: "",
    message: "",
};

// useForm boş kimlikle hata fırlattığı için bu bileşen yalnızca kimlik tanımlıyken render edilmeli.
// Stiller pages/Home.css içindedir.
function ContactForm({ formId }: { formId: string }) {
    const [contactFields, setContactFields] = useState(emptyFields);
    const [contactState, submitContactForm] = useForm(formId);

    useEffect(() => {
        if (contactState.succeeded) {
            setContactFields(emptyFields);
        }
    }, [contactState.succeeded]);

    function handleContactFieldChange(event: ChangeEvent<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>) {
        const { name, value } = event.target;

        setContactFields((current) => ({
            ...current,
            [name]: value,
        }));
    }

    return (
        <form className="template-contact-form" onSubmit={submitContactForm}>
            <div className="template-contact-form-fields">
                <div className="template-contact-row">
                    <div className="template-field">
                        <label htmlFor="contact-name">Ad Soyad</label>
                        <input
                            id="contact-name"
                            name="name"
                            type="text"
                            value={contactFields.name}
                            onChange={handleContactFieldChange}
                            autoComplete="name"
                            placeholder="Ayşe Demir"
                            required
                        />
                    </div>

                    <div className="template-field">
                        <label htmlFor="contact-email">E-posta</label>
                        <input
                            id="contact-email"
                            name="email"
                            type="email"
                            value={contactFields.email}
                            onChange={handleContactFieldChange}
                            autoComplete="email"
                            placeholder="ayse.demir@example.com"
                            required
                        />
                    </div>
                </div>

                <div className="template-field">
                    <label htmlFor="contact-subject">Konu</label>
                    <select
                        id="contact-subject"
                        name="subject"
                        value={contactFields.subject}
                        onChange={handleContactFieldChange}
                        required
                    >
                        <option value="" disabled>Bir konu seçin</option>
                        <option value="Soru">Soru</option>
                        <option value="Öneri">Öneri</option>
                        <option value="İş birliği">İş birliği</option>
                        <option value="Teknik destek">Teknik destek</option>
                        <option value="Diğer">Diğer</option>
                    </select>
                </div>

                <div className="template-field">
                    <label htmlFor="contact-message">Mesaj</label>
                    <textarea
                        id="contact-message"
                        name="message"
                        value={contactFields.message}
                        onChange={handleContactFieldChange}
                        placeholder="Size nasıl yardımcı olabiliriz?"
                        required
                    />
                </div>
            </div>

            <div className="template-contact-actions">
                <p>Bilgileriniz gizlilik standartlarımıza uygun olarak işlenmektedir.</p>
                <button className="template-send-button" type="submit" disabled={contactState.submitting}>
                    <span>{contactState.submitting ? "Gönderiliyor..." : "Mesaj Gönder"}</span>
                    <span aria-hidden="true">→</span>
                </button>
            </div>

            <div className="template-contact-feedback" aria-live="polite">
                {contactState.succeeded && (
                    <p className="success">Mesajınız başarıyla gönderildi. En kısa sürede size dönüş yapacağız.</p>
                )}
                {!contactState.succeeded && contactState.errors && (
                    <p className="error">Mesaj gönderilemedi. Lütfen tekrar deneyin veya doğrudan e-posta gönderin.</p>
                )}
            </div>
        </form>
    );
}

export default ContactForm;
