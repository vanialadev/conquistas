/** Com SMTP_URL envia de verdade. Sem ela, mostra o link no terminal (nunca em produção). */
export async function createMailer({ smtpUrl, from, production }) {
  if (smtpUrl) {
    const { default: nodemailer } = await import('nodemailer');
    const transport = nodemailer.createTransport(smtpUrl);
    return {
      sendReset: (to, link) =>
        transport.sendMail({
          from,
          to,
          subject: 'Recuperar sua senha do Conquistas',
          text: `Para criar uma nova senha, abra o link abaixo. Ele vale por 30 minutos.\n\n${link}\n\nSe não foi você, ignore este e-mail.`,
        }),
    };
  }
  if (production) {
    console.warn('SMTP_URL não definida: a recuperação de senha por e-mail está desligada.');
    return { sendReset: async () => {} };
  }
  return { sendReset: async (to, link) => console.log(`[e-mail de desenvolvimento] para ${to}: ${link}`) };
}
