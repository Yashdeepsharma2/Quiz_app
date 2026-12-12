// Copy local development credentials only. Never print their values.
const fs = require('node:fs');
const path = require('node:path');
const { parseEnv } = require('node:util');
const { execFileSync } = require('node:child_process');
const root = path.resolve(__dirname, '..');
const inputs = ['.env', 'functions/.secret.local', 'local.properties'];
for (const file of inputs) {
    execFileSync('git', ['check-ignore', '-q', '--', file], { cwd: root });
    if (!fs.lstatSync(path.join(root, file)).isFile()) throw Error(`Expected local file: ${file}`);
}
const source = parseEnv(fs.readFileSync(path.join(root, '.env'), 'utf8'));
const { credentials } = require('../functions/cloudinary');
const clouds = Array.from({ length: 7 }, (_, i) => `CLOUDINARY_URL${i + 1}`);
for (const key of clouds) {
    if (source[key]) credentials(source[key]);
}
const keys = [...clouds, 'GEMINI_API_KEY', 'RAZORPAY_KEY_ID', 'RAZORPAY_KEY_SECRET',
    'RAZORPAY_WEBHOOK_SECRET', 'AGORA_APP_ID', 'AGORA_APP_CERTIFICATE'];
if (source.RAZORPAY_KEY_ID && !/^rzp_test_[A-Za-z0-9]+$/.test(source.RAZORPAY_KEY_ID)) {
    throw Error('Use a Razorpay test ID for local development.');
}
if (Boolean(source.RAZORPAY_KEY_ID) !== Boolean(source.RAZORPAY_KEY_SECRET)) {
    throw Error('Set both Razorpay test credentials together.');
}
function sync(file, allowed) {
    const target = path.join(root, file);
    let text = fs.readFileSync(target, 'utf8');
    for (const key of allowed) {
        const value = source[key];
        if (!value) continue; // Blank placeholders must not erase existing values.
        if (/[\r\n"]/.test(value)) throw Error(`Invalid single-line value for ${key}`);
        const line = `${key}=${/[#\s]/.test(value) ? `"${value}"` : value}`;
        const pattern = new RegExp(`^[ \t]*${key}[ \t]*=.*$`, 'gm');
        text = pattern.test(text) ? text.replace(pattern, () => line) : `${text.trimEnd()}\n${line}\n`;
    }
    fs.chmodSync(target, 0o600);
    fs.writeFileSync(target, text);
}
sync('functions/.secret.local', keys);
sync('local.properties', ['RAZORPAY_KEY_ID']);
console.log('Synced local settings:', keys.filter(k => source[k]).join(', '));
