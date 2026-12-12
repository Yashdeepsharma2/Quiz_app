const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const { initializeTestEnvironment, assertFails } = require('@firebase/rules-unit-testing');
const { doc, getDoc, getDocs, setDoc, updateDoc, deleteDoc } = require('firebase/firestore');

// Run serially on the disposable CLI emulator. Both suites use the same demo project.
for (const [file, paths] of [
  ['../firestore.rules', ['unapproved/item', 'unapproved/item/nested/child']],
  ['foundation.rules', ['users/member', 'tests/item/questions/question']],
]) {
  describe(file, () => {
    let env;
    before(async () => {
      if (process.env.FIRESTORE_EMULATOR_HOST !== '127.0.0.1:8080') {
        throw new Error('Use npm run test:foundation with the isolated local emulator');
      }
      env = await initializeTestEnvironment({
        projectId: 'demo-quizx',
        firestore: { host: '127.0.0.1', port: 8080, rules: readFileSync(join(__dirname, file), 'utf8') },
      });
      await env.withSecurityRulesDisabled(async ctx => {
        const db = ctx.firestore();
        for (const path of paths) await setDoc(doc(db, path), { value: 1 });
      });
    });
    after(async () => { if (env) await env.cleanup(); });

    for (const path of paths) {
      for (const actor of ['anonymous', 'member']) {
        it(`denies ${actor} reads and writes at ${path}`, async () => {
          const ctx = actor === 'member' ? env.authenticatedContext(actor) : env.unauthenticatedContext();
          const ref = doc(ctx.firestore(), path);
          await assertFails(getDoc(ref));
          await assertFails(getDocs(ref.parent));
          await assertFails(setDoc(doc(ref.parent, 'new'), { value: 1 }));
          await assertFails(updateDoc(ref, { value: 2 }));
          await assertFails(deleteDoc(ref));
        });
      }
    }
  });
}
