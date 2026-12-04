package pt.minhabiblioteca.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Query("SELECT * FROM books ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books")
    suspend fun getAll(): List<Book>

    @Query("SELECT COUNT(*) FROM books")
    fun count(): Flow<Int>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observe(id: Long): Flow<Book?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun get(id: Long): Book?

    @Query("SELECT * FROM books WHERE isbn = :isbn LIMIT 1")
    suspend fun byIsbn(isbn: String): Book?

    @Query("SELECT * FROM books WHERE title = :title LIMIT 1")
    suspend fun byTitle(title: String): Book?

    /**
     * mode: 0 = tudo, 1 = autor, 2 = título, 3 = tema, 4 = colecção.
     * q já vem normalizado e com % à volta.
     */
    @Query(
        """
        SELECT * FROM books WHERE
          (:mode = 0 AND (searchTitle LIKE :q OR searchAuthors LIKE :q OR searchSubjects LIKE :q
                          OR searchSeries LIKE :q OR searchExtra LIKE :q OR isbn LIKE :q))
          OR (:mode = 1 AND searchAuthors LIKE :q)
          OR (:mode = 2 AND searchTitle LIKE :q)
          OR (:mode = 3 AND searchSubjects LIKE :q)
          OR (:mode = 4 AND searchSeries LIKE :q)
        ORDER BY addedAt DESC
        """
    )
    fun search(q: String, mode: Int): Flow<List<Book>>

    @Query("SELECT COALESCE(MAX(shelfOrder), 0) FROM books")
    suspend fun maxOrder(): Double

    @Update
    suspend fun updateAll(books: List<Book>)

    @Insert
    suspend fun insert(book: Book): Long

    @Update
    suspend fun update(book: Book)

    @Delete
    suspend fun delete(book: Book)
}
