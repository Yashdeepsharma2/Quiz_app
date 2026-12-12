const { randomUUID } = require("node:crypto");

// Never accept a cloud name, credentials or a delivery policy from a client.
const routes = Object.freeze({
    chat: 1, question: 2, optionA: 3, optionB: 4, optionC: 3, optionD: 4,
    solution: 5, explanation: 5, quizThumbnail: 6, batchThumbnail: 6,
    materialThumbnail: 6, aiThumbnail: 6, avatar: 7
});
function route(kind) {
    if (typeof kind !== 'string' || !Object.hasOwn(routes, kind)) throw Error('Unknown media kind');
    const slot = routes[kind];
    return { secret: `CLOUDINARY_URL${slot}`, delivery: [1, 5].includes(slot) ? 'authenticated' : 'upload' };
}
function credentials(value) {
    const match = /^cloudinary:\/\/(\d+):([a-zA-Z0-9_-]+)@([a-zA-Z0-9_-]+)$/.exec(value);
    if (!match) throw Error('Invalid Cloudinary configuration');
    const [, key, secret, cloud] = match;
    return { key, secret, cloud };
}
function options(kind, env) {
    const { secret: name, delivery } = route(kind);
    const { key, secret, cloud } = credentials(env[name]);
    return { cloud_name: cloud, api_key: key, api_secret: secret, type: delivery,
        resource_type: 'image', secure: true, signature_algorithm: 'sha256' };
}
async function uploadImage(kind, bytes, env = process.env, sdk = require('cloudinary').v2) {
    const config = options(kind, env);
    const public_id = `quizx/${kind}/${randomUUID()}`;
    const result = await new Promise((resolve, reject) => {
        sdk.uploader.upload_stream({ ...config, public_id, overwrite: false,
            allowed_formats: ['jpg', 'jpeg', 'png', 'webp'], timeout: 30000 },
        (error, image) => error ? reject(error) : resolve(image)).end(bytes);
    });
    if (result.public_id !== public_id || result.type !== config.type || !/^(jpg|jpeg|png|webp)$/.test(result.format)) {
        throw Error('Unexpected upload response');
    }
    if (config.type === 'authenticated') return `${public_id}.${result.format}`;
    if (!result.secure_url?.startsWith(`https://res.cloudinary.com/${config.cloud_name}/image/upload/`)) {
        throw Error('Unexpected media URL');
    }
    return result.secure_url;
}
function privateLink(kind, asset, env = process.env) {
    const config = options(kind, env);
    if (config.type !== 'authenticated' || !new RegExp(`^quizx/${kind}/[0-9a-f-]{36}\\.(jpg|jpeg|png|webp)$`).test(asset)) {
        throw Error('Invalid private asset');
    }
    const [id, format] = asset.split('.');
    return require('cloudinary').v2.utils.private_download_url(id, format, {
        ...config, expires_at: Math.floor(Date.now() / 1000) + 90
    });
}
module.exports = { route, credentials, uploadImage, privateLink };
