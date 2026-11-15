with open('feature/creator/src/main/java/com/studypur/quizx/creator/questions/ManageQuestions.kt', 'r') as f:
    content = f.read()

import re

# We will replace the onMoveUp and onMoveDown lambdas
new_lambdas = '''
                        onMoveUp = if (index > 0) {
                            { viewModel.moveQuestion(q.questionId, moveUp = true) }
                        } else null,
                        onMoveDown = if (index < filteredQuestions.size - 1) {
                            { viewModel.moveQuestion(q.questionId, moveUp = false) }
                        } else null
'''

content = re.sub(
    r'onMoveUp = if \(index > 0\) \{[\s\S]*?\} else null,\n\s*onMoveDown = if \(index < filteredQuestions.size - 1\) \{[\s\S]*?\} else null',
    new_lambdas.strip(),
    content
)

with open('feature/creator/src/main/java/com/studypur/quizx/creator/questions/ManageQuestions.kt', 'w') as f:
    f.write(content)
