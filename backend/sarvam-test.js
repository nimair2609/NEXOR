require('dotenv').config({ path: __dirname + '/.env' });
const { SarvamAIClient } = require('sarvamai');

async function main() {
  const apiKey = process.env.SARVAM_API_KEY;
  if (!apiKey) {
    throw new Error('SARVAM_API_KEY is not set in backend/.env');
  }

  const client = new SarvamAIClient({ apiSubscriptionKey: apiKey });
  const response = await client.chat.completions({
    model: 'sarvam-105b',
    messages: [
      { role: 'user', content: 'Hello Sarvam! Reply in one short friendly sentence.' }
    ]
  });

  console.log(response.choices[0].message.content);
}

main().catch((err) => {
  console.error('Sarvam chat completion failed:', err.message);
  process.exit(1);
});
