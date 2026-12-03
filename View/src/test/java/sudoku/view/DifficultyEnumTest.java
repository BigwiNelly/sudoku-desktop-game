package sudoku.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import sudoku.model.models.SudokuBoard;
import sudoku.model.solver.BacktrackingSudokuSolver;

/**
 * Unit tests for DifficultyEnum, which removes numbers from a solved board
 * to create the puzzle the player sees.
 */
class DifficultyEnumTest {

    private SudokuBoard board;

    @BeforeEach
    void setUp() throws Exception {
        // Start every test with a fully solved board (no empty cells)
        board = new SudokuBoard(new BacktrackingSudokuSolver());
        board.solveGame();
    }

    @ParameterizedTest
    @CsvSource({ "EASY, 30", "MEDIUM, 50", "HARD, 70" })
    void clearsTheRightNumberOfCells(DifficultyEnum difficulty, int expectedEmptyCells) {
        difficulty.clearSudokuFieldsFromSudokuBoardBasedOnDifficulty(board);

        assertEquals(expectedEmptyCells, countEmptyCells(board));
    }

    @Test
    void onlyEmptiesCellsAndNeverChangesTheOthers() {
        // Remember the solved numbers before clearing
        int[][] before = new int[9][9];
        for (int x = 0; x < 9; x++) {
            for (int y = 0; y < 9; y++) {
                before[x][y] = board.getField(x, y).getValue();
            }
        }

        DifficultyEnum.MEDIUM.clearSudokuFieldsFromSudokuBoardBasedOnDifficulty(board);

        // Every cell is now either empty (0) or still has its original number
        for (int x = 0; x < 9; x++) {
            for (int y = 0; y < 9; y++) {
                int value = board.getField(x, y).getValue();
                if (value != 0) {
                    assertEquals(before[x][y], value);
                }
            }
        }
    }

    private int countEmptyCells(SudokuBoard sudokuBoard) {
        int empty = 0;
        for (int x = 0; x < 9; x++) {
            for (int y = 0; y < 9; y++) {
                if (sudokuBoard.getField(x, y).getValue() == 0) {
                    empty++;
                }
            }
        }
        return empty;
    }
}